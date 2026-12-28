package com.example.helldivers2wrist_pad.viewmodel

import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.helldivers2wrist_pad.model.Direction
import com.example.helldivers2wrist_pad.feedback.FeedbackEvent
import com.example.helldivers2wrist_pad.feedback.FeedbackKind
import com.example.helldivers2wrist_pad.feedback.FeedbackQueue
import com.example.helldivers2wrist_pad.feedback.HapticsPatterns
import com.example.helldivers2wrist_pad.advisor.DamageProfile
import com.example.helldivers2wrist_pad.advisor.EnemyPart
import com.example.helldivers2wrist_pad.advisor.SessionRecord
import com.example.helldivers2wrist_pad.advisor.StratagemRoles
import com.example.helldivers2wrist_pad.advisor.UsageTracker
import com.example.helldivers2wrist_pad.model.Stratagem
import com.example.helldivers2wrist_pad.network.Message
import com.example.helldivers2wrist_pad.network.WebSocketManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import java.util.*
import javax.inject.Inject

@HiltViewModel
class StratagemViewModel @Inject constructor(
    private val webSocketManager: WebSocketManager,
    private val vibrator: Vibrator,
    @ApplicationContext private val context: Context
) : ViewModel() {

    private val json = Json { ignoreUnknownKeys = true }
    
    private val _allStratagems = MutableStateFlow<List<Stratagem>>(emptyList())
    val allStratagems: StateFlow<List<Stratagem>> = _allStratagems.asStateFlow()

    private val _selectedIds = MutableStateFlow<Set<String>>(setOf("reinforce", "sos_beacon", "resupply"))
    val selectedIds: StateFlow<Set<String>> = _selectedIds.asStateFlow()

    private val _inputBuffer = MutableStateFlow<List<Direction>>(emptyList())
    val inputBuffer: StateFlow<List<Direction>> = _inputBuffer.asStateFlow()

    private val _candidates = MutableStateFlow<List<Stratagem>>(emptyList())
    val candidates: StateFlow<List<Stratagem>> = _candidates.asStateFlow()

    private val _isSuccess = MutableStateFlow(false)
    val isSuccess: StateFlow<Boolean> = _isSuccess.asStateFlow()

    private val _isFailure = MutableStateFlow(false)
    val isFailure: StateFlow<Boolean> = _isFailure.asStateFlow()

    private val _cooldowns = MutableStateFlow<Map<String, Long>>(emptyMap())
    val cooldowns: StateFlow<Map<String, Long>> = _cooldowns.asStateFlow()

    private val _remainingUses = MutableStateFlow<Map<String, Int>>(emptyMap())
    val remainingUses: StateFlow<Map<String, Int>> = _remainingUses.asStateFlow()

    private val _isRearming = MutableStateFlow(false)
    val isRearming: StateFlow<Boolean> = _isRearming.asStateFlow()

    // Active stratagem being inputted on the Input Screen
    private val _activeStratagem = MutableStateFlow<Stratagem?>(null)
    val activeStratagem: StateFlow<Stratagem?> = _activeStratagem.asStateFlow()

    // Tracks which arrow in the sequence the user needs to enter next
    private val _currentInputIndex = MutableStateFlow(0)
    val currentInputIndex: StateFlow<Int> = _currentInputIndex.asStateFlow()

    // --- Advisor / damage / usage (phase 1) ---
    private val _roles = MutableStateFlow<List<StratagemRoles>>(emptyList())
    val roles: StateFlow<List<StratagemRoles>> = _roles.asStateFlow()

    private val _damageProfiles = MutableStateFlow<List<DamageProfile>>(emptyList())
    val damageProfiles: StateFlow<List<DamageProfile>> = _damageProfiles.asStateFlow()

    private val _enemyParts = MutableStateFlow<List<EnemyPart>>(emptyList())
    val enemyParts: StateFlow<List<EnemyPart>> = _enemyParts.asStateFlow()

    /** stratagem id -> times successfully called in this mission */
    private val _sessionUses = MutableStateFlow<Map<String, Int>>(emptyMap())
    val sessionUses: StateFlow<Map<String, Int>> = _sessionUses.asStateFlow()

    private val _sessionHistory = MutableStateFlow<List<SessionRecord>>(emptyList())
    val sessionHistory: StateFlow<List<SessionRecord>> = _sessionHistory.asStateFlow()

    private var sessionStartedAtMs: Long = 0L

    // --- Live feedback (banners + haptics) ---
    private val feedbackQueue = FeedbackQueue(maxVisible = 3, dedupeWindowMs = 4_000L)

    /** Banners to show right now, highest priority first. Expire by TTL. */
    private val _feedbackEvents = MutableStateFlow<List<FeedbackEvent>>(emptyList())
    val feedbackEvents: StateFlow<List<FeedbackEvent>> = _feedbackEvents.asStateFlow()

    private val feedbackPrefs = context.getSharedPreferences("feedback_prefs", Context.MODE_PRIVATE)

    private val _hapticsEnabled = MutableStateFlow(feedbackPrefs.getBoolean("haptics_enabled", true))
    val hapticsEnabled: StateFlow<Boolean> = _hapticsEnabled.asStateFlow()

    /** Unused-stratagem reminder fires at most once per mission. */
    private var unusedReminderSent = false

    init {
        loadStratagems()
        loadAdvisorData()
        loadSessionHistory()
        observeConnectionForFeedback()
        startFeedbackTicker()
    }

    fun dismissFeedback(id: String) {
        if (feedbackQueue.dismiss(id)) publishFeedback()
    }

    fun setHapticsEnabled(enabled: Boolean) {
        _hapticsEnabled.value = enabled
        feedbackPrefs.edit().putBoolean("haptics_enabled", enabled).apply()
    }

    /**
     * Enqueue a feedback event and vibrate its pattern. By default vibration
     * happens only when the event is newly shown — repeats merged by the
     * queue's dedupe window stay silent, so a repeated READY does not buzz
     * again. Direct input feedback (INPUT_OK / FAILURE) passes
     * [alwaysVibrate]: every arrow press must be felt even though the
     * banner itself is deduplicated into one.
     */
    private fun emitFeedback(
        kind: FeedbackKind,
        title: String,
        message: String,
        stratagemId: String? = null,
        dedupeKey: String,
        alwaysVibrate: Boolean = false,
    ) {
        val now = System.currentTimeMillis()
        val event = FeedbackEvent(
            id = "$dedupeKey@$now",
            kind = kind,
            title = title,
            message = message,
            stratagemId = stratagemId,
            createdAtMs = now,
            dedupeKey = dedupeKey,
        )
        val isNew = feedbackQueue.enqueue(event, now)
        publishFeedback(now)
        if (isNew || alwaysVibrate) vibrateFor(kind)
    }

    private fun publishFeedback(nowMs: Long = System.currentTimeMillis()) {
        val visible = feedbackQueue.visible(nowMs)
        if (visible != _feedbackEvents.value) _feedbackEvents.value = visible
    }

    private fun vibrateFor(kind: FeedbackKind) {
        if (!_hapticsEnabled.value) return
        val pattern = HapticsPatterns.patternFor(kind) ?: return
        if (!vibrator.hasVibrator()) return
        vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
    }

    /** Prune expired banners and check the once-per-mission unused reminder. */
    private fun startFeedbackTicker() {
        viewModelScope.launch {
            while (true) {
                delay(250)
                val now = System.currentTimeMillis()
                publishFeedback(now)
                maybeRemindUnused(now)
            }
        }
    }

    /**
     * Unused reminder rule (once per mission, deliberately not nagging):
     * at least 5 minutes into the mission, at least 3 stratagems already
     * called in, and some loadout stratagem (Eagle Rearm excluded — it is
     * a utility command, not a pick) still never used.
     */
    private fun maybeRemindUnused(nowMs: Long) {
        if (unusedReminderSent || sessionStartedAtMs == 0L) return
        if (nowMs - sessionStartedAtMs < 5 * 60_000L) return
        if (_sessionUses.value.values.sum() < 3) return
        val unused = _candidates.value.filter {
            it.name != "Eagle Rearm" && (_sessionUses.value[it.id] ?: 0) == 0
        }
        if (unused.isEmpty()) return
        unusedReminderSent = true
        val names = unused.take(3).joinToString(", ") { it.name.uppercase() }
        val extra = if (unused.size > 3) " +${unused.size - 3} MORE" else ""
        emitFeedback(
            kind = FeedbackKind.UNUSED_REMINDER,
            title = "STILL UNUSED THIS MISSION",
            message = names + extra,
            dedupeKey = "unused_reminder",
        )
    }

    /** CONNECTION_LOST on a live link dropping, CONNECTION_RESTORED only
     *  when a previously lost link comes back (not on first connect). */
    private fun observeConnectionForFeedback() {
        viewModelScope.launch {
            var previous: WebSocketManager.ConnectionState? = null
            var linkWasLost = false
            webSocketManager.connectionState.collect { state ->
                val wasConnected = previous is WebSocketManager.ConnectionState.Connected
                when {
                    wasConnected && (state is WebSocketManager.ConnectionState.Disconnected ||
                        state is WebSocketManager.ConnectionState.Failed) -> {
                        linkWasLost = true
                        emitFeedback(
                            kind = FeedbackKind.CONNECTION_LOST,
                            title = "CONNECTION LOST",
                            message = "Uplink to the host dropped",
                            dedupeKey = "connection_lost",
                        )
                    }
                    state is WebSocketManager.ConnectionState.Connected && linkWasLost -> {
                        linkWasLost = false
                        emitFeedback(
                            kind = FeedbackKind.CONNECTION_RESTORED,
                            title = "CONNECTION RESTORED",
                            message = "Uplink re-established",
                            dedupeKey = "connection_restored",
                        )
                    }
                }
                previous = state
            }
        }
    }

    private fun loadAdvisorData() {
        fun <T> readAsset(name: String, decode: (String) -> List<T>): List<T> = try {
            decode(context.assets.open(name).bufferedReader().use { it.readText() })
        } catch (e: Exception) {
            android.util.Log.e("StratagemViewModel", "Error loading $name: ${e.message}")
            emptyList()
        }
        _roles.value = readAsset("stratagem_roles.json") { json.decodeFromString(it) }
        _damageProfiles.value = readAsset("damage_profiles.json") { json.decodeFromString(it) }
        _enemyParts.value = readAsset("enemy_parts.json") { json.decodeFromString(it) }
    }

    private val historyFile get() = java.io.File(context.filesDir, "session_history.json")

    private fun loadSessionHistory() {
        try {
            if (historyFile.exists()) {
                _sessionHistory.value = json.decodeFromString(historyFile.readText())
            }
        } catch (e: Exception) {
            android.util.Log.e("StratagemViewModel", "Error loading session history: ${e.message}")
        }
    }

    private fun persistSessionHistory() {
        try {
            historyFile.writeText(json.encodeToString(
                kotlinx.serialization.builtins.ListSerializer(SessionRecord.serializer()),
                _sessionHistory.value,
            ))
        } catch (e: Exception) {
            android.util.Log.e("StratagemViewModel", "Error saving session history: ${e.message}")
        }
    }

    /** Archive the current mission into history and reset counters. */
    fun endSession() {
        if (sessionStartedAtMs == 0L) return
        val record = SessionRecord(
            startedAtEpochMs = sessionStartedAtMs,
            endedAtEpochMs = System.currentTimeMillis(),
            uses = _sessionUses.value,
            loadoutIds = _candidates.value.mapNotNull { it.id },
        )
        if (record.totalUses > 0 || record.loadoutIds.isNotEmpty()) {
            _sessionHistory.value = listOf(record) + _sessionHistory.value
            persistSessionHistory()
        }
        sessionStartedAtMs = 0L
        _sessionUses.value = emptyMap()
    }

    private fun loadStratagems() {
        try {
            val jsonFiles = listOf(
                "stratagems_support.json",
                "stratagems_orbital.json",
                "stratagems_eagle.json",
                "stratagems_backpacks.json",
                "stratagems_sentries.json",
                "stratagems_vehicles.json",
                "stratagems_emplacements.json",
                "stratagems_mission.json"
            )

            val combinedList = mutableListOf<Stratagem>()

            jsonFiles.forEach { fileName ->
                try {
                    val jsonString = context.assets.open(fileName).bufferedReader().use { it.readText() }
                    val list = json.decodeFromString<List<Stratagem>>(jsonString).map { strat ->
                        val id = strat.id ?: strat.name.lowercase().replace(" ", "_").replace("-", "_")
                        
                        // Root asset folder for icons is 'i'
                        val finalIconPath = strat.iconPath?.let { path ->
                            "file:///android_asset/i/$path"
                        } ?: run {
                            "file:///android_asset/i/Support_Weapons/Machine_Gun_Stratagem_Icon.svg"
                        }
                        
                        strat.copy(id = id, iconPath = finalIconPath)
                    }
                    combinedList.addAll(list)
                } catch (e: Exception) {
                    android.util.Log.e("StratagemViewModel", "Error loading $fileName: ${e.message}")
                }
            }

            _allStratagems.value = combinedList
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun toggleSelection(id: String) {
        val current = _selectedIds.value
        val stratagem = _allStratagems.value.find { it.id == id } ?: return
        
        if (current.contains(id)) {
            if (current.size > 1) {
                var nextSelection = current - id
                
                // If we removed the last Eagle, also remove Rearm
                val remainingStrats = _allStratagems.value.filter { nextSelection.contains(it.id) }
                if (remainingStrats.none { it.category == "Eagle Strikes" && it.name != "Eagle Rearm" }) {
                    val rearm = _allStratagems.value.find { it.name == "Eagle Rearm" }
                    rearm?.id?.let { nextSelection = nextSelection - it }
                }
                
                _selectedIds.value = nextSelection
            }
        } else {
            if (current.size < 20) {
                var nextSelection = current + id
                
                // If we added an Eagle, also auto-add Rearm
                if (stratagem.category == "Eagle Strikes" && stratagem.name != "Eagle Rearm") {
                    val rearm = _allStratagems.value.find { it.name == "Eagle Rearm" }
                    rearm?.id?.let { nextSelection = nextSelection + it }
                }
                
                _selectedIds.value = nextSelection
            }
        }
    }

    fun startSession() {
        val selected = _allStratagems.value.filter { strat -> 
            strat.id?.let { _selectedIds.value.contains(it) } ?: false 
        }

        // Initialize uses for Eagle stratagems
        val initialUses = mutableMapOf<String, Int>()
        selected.forEach { strat ->
            if (strat.category == "Eagle Strikes" && strat.name != "Eagle Rearm") {
                val uses = strat.uses?.toIntOrNull() ?: 0
                strat.id?.let { initialUses[it] = uses }
            }
        }

        _remainingUses.value = initialUses
        _candidates.value = selected
        _sessionUses.value = emptyMap()
        sessionStartedAtMs = System.currentTimeMillis()
        _inputBuffer.value = emptyList()
        _isRearming.value = false
        unusedReminderSent = false
        feedbackQueue.clear()
        publishFeedback()
    }

    /**
     * Called when the user taps a stratagem icon on the grid.
     * Sets the active stratagem and resets input state.
     */
    fun selectStratagem(stratagem: Stratagem) {
        _activeStratagem.value = stratagem
        _currentInputIndex.value = 0
        _inputBuffer.value = emptyList()
    }

    /**
     * Called when leaving the Input Screen back to the grid.
     * Clears active stratagem and resets input state.
     */
    fun clearActiveStratagem() {
        _activeStratagem.value = null
        _currentInputIndex.value = 0
        _inputBuffer.value = emptyList()
    }

    fun onGesture(direction: Direction) {
        if (_isSuccess.value || _isFailure.value) return
        if (webSocketManager.connectionState.value !is WebSocketManager.ConnectionState.Connected) return

        val active = _activeStratagem.value ?: return

        viewModelScope.launch {
            val newBuffer = _inputBuffer.value + direction
            _inputBuffer.value = newBuffer

            webSocketManager.sendMessage(Message.Input(UUID.randomUUID().toString(), direction))

            val expectedDir = active.sequence.getOrNull(_currentInputIndex.value)

            if (direction == expectedDir) {
                // Correct input
                _currentInputIndex.value = _currentInputIndex.value + 1

                // Check if the full sequence is complete
                if (_currentInputIndex.value >= active.sequence.size) {
                    handleSuccess()
                } else {
                    // Short tick + tiny banner; dedupe merges rapid arrows
                    // into one refreshed event instead of a stack.
                    emitFeedback(
                        kind = FeedbackKind.INPUT_OK,
                        title = "${direction.name} OK",
                        message = "${_currentInputIndex.value} / ${active.sequence.size} entered",
                        stratagemId = active.id,
                        dedupeKey = "input_ok:${active.id}",
                        alwaysVibrate = true,
                    )
                }
            } else {
                // Wrong input — reset with Ctrl flicker
                handleFailureWithCtrlReset()
            }
        }
    }

    private fun handleSuccess() {
        viewModelScope.launch {
            val match = _candidates.value.find { it.sequence == _inputBuffer.value }
            _isSuccess.value = true
            emitFeedback(
                kind = FeedbackKind.SUCCESS,
                title = "SEQUENCE ACCEPTED",
                message = (match?.name ?: _activeStratagem.value?.name ?: "Stratagem").uppercase() + " called in",
                stratagemId = match?.id,
                dedupeKey = "success:${match?.id}",
            )
            
            if (match != null) {
                match.id?.let { _sessionUses.value = UsageTracker.recordUse(_sessionUses.value, it) }
                if (match.name == "Eagle Rearm") {
                    triggerRearm()
                } else {
                    handleStratagemUsage(match)
                }
            }
            
            delay(500)
            resetModule()
            _isSuccess.value = false
        }
    }

    private fun handleStratagemUsage(stratagem: Stratagem) {
        val id = stratagem.id ?: return
        
        if (stratagem.category == "Eagle Strikes") {
            // Deduct use
            val current = _remainingUses.value[id] ?: 0
            val next = (current - 1).coerceAtLeast(0)
            val newUses = _remainingUses.value + (id to next)
            _remainingUses.value = newUses

            // Warn exactly at the transitions that matter: one left, none left.
            when (next) {
                1 -> emitFeedback(
                    kind = FeedbackKind.LAST_USE,
                    title = "LAST USE",
                    message = stratagem.name.uppercase() + " has 1 use left before rearm",
                    stratagemId = id,
                    dedupeKey = "last_use:$id",
                )
                0 -> emitFeedback(
                    kind = FeedbackKind.DEPLETED,
                    title = "DEPLETED",
                    message = stratagem.name.uppercase() + " is out of uses until rearm",
                    stratagemId = id,
                    dedupeKey = "depleted:$id",
                )
            }

            // Apply universal 15s Eagle cooldown to ALL Eagle strikes
            applyUniversalEagleCooldown()

            // Check for automatic rearm
            val totalRemaining = newUses.values.sum()
            if (totalRemaining == 0) {
                triggerRearm()
            }
        } else {
            startCooldown(stratagem)
        }
    }

    private fun applyUniversalEagleCooldown() {
        val endTime = System.currentTimeMillis() + (15 * 1000)
        val newCooldowns = _cooldowns.value.toMutableMap()
        
        _candidates.value.forEach { strat ->
            if (strat.category == "Eagle Strikes" && strat.name != "Eagle Rearm") {
                strat.id?.let { newCooldowns[it] = endTime }
            }
        }
        _cooldowns.value = newCooldowns

        viewModelScope.launch {
            delay(15 * 1000)
            // Remove the 15s cooldown for Eagle items, but don't overwrite if they are rearming
            if (!_isRearming.value) {
                val updated = _cooldowns.value.toMutableMap()
                var clearedAny = false
                _candidates.value.forEach { strat ->
                    if (strat.category == "Eagle Strikes" && strat.name != "Eagle Rearm") {
                        strat.id?.let {
                            if (updated[it] == endTime) {
                                updated.remove(it)
                                clearedAny = true
                            }
                        }
                    }
                }
                _cooldowns.value = updated
                // One shared READY for all Eagles, not one banner per strike.
                if (clearedAny) {
                    emitFeedback(
                        kind = FeedbackKind.READY,
                        title = "EAGLE STRIKES READY",
                        message = "Eagle cooldown complete",
                        dedupeKey = "ready:eagle",
                    )
                }
            }
        }
    }

    private fun triggerRearm() {
        if (_isRearming.value) return
        _isRearming.value = true
        emitFeedback(
            kind = FeedbackKind.REARM_STARTED,
            title = "EAGLE REARMING",
            message = "Eagle strikes unavailable for 120s",
            dedupeKey = "rearm_started",
        )

        val rearmTimeSec = 120L
        val endTime = System.currentTimeMillis() + (rearmTimeSec * 1000)
        
        // Lock all Eagle stratagems including the rearm command itself
        val newCooldowns = _cooldowns.value.toMutableMap()
        _candidates.value.forEach { strat ->
            if (strat.category == "Eagle Strikes") {
                strat.id?.let { newCooldowns[it] = endTime }
            }
        }
        _cooldowns.value = newCooldowns

        viewModelScope.launch {
            delay(rearmTimeSec * 1000)
            
            // Refill all Eagle uses
            val restoredUses = _remainingUses.value.toMutableMap()
            _candidates.value.forEach { strat ->
                if (strat.category == "Eagle Strikes" && strat.name != "Eagle Rearm") {
                    val max = strat.uses?.toIntOrNull() ?: 0
                    strat.id?.let { restoredUses[it] = max }
                }
            }
            
            _remainingUses.value = restoredUses
            _isRearming.value = false
            
            // Clear rearm-specific cooldowns
            val finalCooldowns = _cooldowns.value.toMutableMap()
            _candidates.value.forEach { strat ->
                if (strat.category == "Eagle Strikes") {
                    strat.id?.let { if (finalCooldowns[it] == endTime) finalCooldowns.remove(it) }
                }
            }
            _cooldowns.value = finalCooldowns

            emitFeedback(
                kind = FeedbackKind.REARM_DONE,
                title = "EAGLE REARMED",
                message = "All Eagle uses restored",
                dedupeKey = "rearm_done",
            )
        }
    }

    private fun startCooldown(stratagem: Stratagem) {
        val cooldownStr = stratagem.cooldown ?: return
        val id = stratagem.id ?: return
        // Parse "480s" or "120s (Rearm)" or "70s"
        val seconds = cooldownStr.filter { it.isDigit() }.toLongOrNull() ?: return
        
        if (seconds <= 0) return

        viewModelScope.launch {
            val endTime = System.currentTimeMillis() + (seconds * 1000)
            _cooldowns.value = _cooldowns.value + (id to endTime)

            delay(seconds * 1000)

            // Only the cooldown this call started may announce READY; if a
            // newer cooldown replaced it, that one announces itself later.
            if (_cooldowns.value[id] == endTime) {
                _cooldowns.value = _cooldowns.value - id
                emitFeedback(
                    kind = FeedbackKind.READY,
                    title = stratagem.name.uppercase() + " READY",
                    message = "Cooldown complete",
                    stratagemId = id,
                    dedupeKey = "ready:$id",
                )
            }
        }
    }

    /**
     * On wrong input: vibrate, release Ctrl briefly, re-press Ctrl
     * (to reset the in-game stratagem menu), then reset the arrow sequence.
     */
    private fun handleFailureWithCtrlReset() {
        viewModelScope.launch {
            _isFailure.value = true
            emitFeedback(
                kind = FeedbackKind.FAILURE,
                title = "WRONG INPUT",
                message = "Sequence reset - start the code again",
                stratagemId = _activeStratagem.value?.id,
                dedupeKey = "failure:${_activeStratagem.value?.id}",
                alwaysVibrate = true,
            )

            // Release Ctrl
            webSocketManager.sendMessage(Message.ModeExit(UUID.randomUUID().toString()))
            // Short pause so the game registers the release
            delay(200)
            // Re-press Ctrl to re-open the stratagem menu
            webSocketManager.sendMessage(Message.ModeEnter(UUID.randomUUID().toString()))

            // Reset input progress
            _currentInputIndex.value = 0
            _inputBuffer.value = emptyList()

            delay(300)
            _isFailure.value = false
        }
    }

    fun resetModule() {
        _inputBuffer.value = emptyList()
        val selected = _allStratagems.value.filter { strat ->
            strat.id?.let { _selectedIds.value.contains(it) } ?: false
        }
        _candidates.value = selected
    }
}
