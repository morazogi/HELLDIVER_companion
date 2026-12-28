package com.example.helldivers2wrist_pad.advisor

import kotlin.math.ceil

/**
 * Live mission intelligence over per-stratagem state: what is ready now, what
 * frees up next and in how many seconds, what has never been called in, and
 * last-use / depleted warnings. Pure logic with an injected clock - unit
 * tested.
 *
 * Coordinator wiring note: the ViewModel already exposes cooldown end times,
 * remaining uses, session uses and a rearming flag. Map those into
 * [StratagemState] at the call site (rearm end time is not exposed yet, so
 * [StratagemState.rearmReadyAtMs] stays null until it is). The unused
 * reminder is returned as data in [MissionIntelReport.reminder] for the
 * feedback queue to surface; this file emits no UI events itself.
 */

data class StratagemState(
    val id: String,
    val name: String,
    /** Epoch ms when the cooldown ends; null = not on cooldown. */
    val readyAtMs: Long? = null,
    /** null = unlimited / not tracked. */
    val usesLeft: Int? = null,
    val timesUsed: Int = 0,
    val isEagle: Boolean = false,
    /** Epoch ms when the shared Eagle rearm finishes; Eagles only. */
    val rearmReadyAtMs: Long? = null,
)

enum class IntelWarning { LAST_USE, DEPLETED, UNUSED }

data class IntelEntry(
    val id: String,
    val name: String,
    val readyNow: Boolean,
    /** Whole seconds until ready, rounded up; 0 when ready or depleted. */
    val cooldownRemainingSec: Long,
    val usesLeft: Int?,
    val warnings: List<IntelWarning>,
)

data class MissionIntelReport(
    val entries: List<IntelEntry>,
    /** Ready right now, in input order. */
    val readyNow: List<IntelEntry>,
    /** The next stratagem to come off cooldown, if any is waiting. */
    val nextReady: IntelEntry?,
    val nextReadyInSec: Long?,
    val unusedIds: List<String>,
    /** Reminder text for the feedback queue, or null when not due. */
    val reminder: String?,
)

object MissionIntel {

    const val DEFAULT_UNUSED_REMINDER_AFTER_MS: Long = 5 * 60 * 1000L

    /**
     * @param nowMs injected clock.
     * @param missionElapsedMs how long the mission has been running; when
     *   null the unused reminder is due immediately if anything is unused.
     * @param unusedReminderAfterMs grace period before nagging about unused
     *   stratagems.
     */
    fun analyze(
        states: List<StratagemState>,
        nowMs: Long,
        missionElapsedMs: Long? = null,
        unusedReminderAfterMs: Long = DEFAULT_UNUSED_REMINDER_AFTER_MS,
    ): MissionIntelReport {
        val entries = states.map { state ->
            val effectiveReadyAt = maxOf(
                state.readyAtMs ?: 0L,
                if (state.isEagle) state.rearmReadyAtMs ?: 0L else 0L,
            )
            val remainingMs = effectiveReadyAt - nowMs
            val remainingSec = if (remainingMs > 0) ceil(remainingMs / 1000.0).toLong() else 0L
            val depleted = state.usesLeft == 0
            val warnings = buildList {
                if (depleted) add(IntelWarning.DEPLETED)
                if (state.usesLeft == 1) add(IntelWarning.LAST_USE)
                if (state.timesUsed == 0) add(IntelWarning.UNUSED)
            }
            IntelEntry(
                id = state.id,
                name = state.name,
                readyNow = remainingSec == 0L && !depleted,
                cooldownRemainingSec = if (depleted) 0L else remainingSec,
                usesLeft = state.usesLeft,
                warnings = warnings,
            )
        }

        val waiting = entries.filter {
            it.cooldownRemainingSec > 0 && IntelWarning.DEPLETED !in it.warnings
        }
        val nextReady = waiting.minByOrNull { it.cooldownRemainingSec }
        val unused = states.filter { it.timesUsed == 0 }
        val reminderDue = unused.isNotEmpty() &&
            (missionElapsedMs == null || missionElapsedMs >= unusedReminderAfterMs)

        return MissionIntelReport(
            entries = entries,
            readyNow = entries.filter { it.readyNow },
            nextReady = nextReady,
            nextReadyInSec = nextReady?.cooldownRemainingSec,
            unusedIds = unused.map { it.id },
            reminder = if (reminderDue) {
                "Unused so far: ${unused.joinToString { it.name }} - " +
                    "call them in or they are wasted slots."
            } else null,
        )
    }
}
