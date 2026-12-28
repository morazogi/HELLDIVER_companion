package com.example.helldivers2wrist_pad.feedback

/**
 * Pure-Kotlin live feedback model: no Android / Compose types in this file,
 * so it is unit-testable on the JVM and reusable by other topics.
 *
 * Time is always injected by the caller ([FeedbackEvent.createdAtMs] and the
 * `nowMs` parameters) — nothing here reads a clock, which keeps every rule
 * deterministic in tests.
 */

/** What happened. Drives banner styling, queue priority/TTL and haptics. */
enum class FeedbackKind {
    INPUT_OK,
    SUCCESS,
    FAILURE,
    READY,
    REARM_STARTED,
    REARM_DONE,
    LAST_USE,
    DEPLETED,
    CONNECTION_LOST,
    CONNECTION_RESTORED,
    UNUSED_REMINDER,
    INFO,
}

/**
 * One user-facing feedback event (banner + optional vibration).
 *
 * [priority] and [ttlMs] are derived from [kind] only, so producers cannot
 * accidentally create a low-priority failure or a banner that never expires.
 * Higher [priority] wins screen space; see [FeedbackQueue].
 *
 * [dedupeKey] identifies "the same thing happening again" (typically
 * `"<kind>:<stratagemId>"`). Repeat events with the same key inside the
 * queue's dedupe window merge into one banner instead of stacking.
 */
data class FeedbackEvent(
    val id: String,
    val kind: FeedbackKind,
    val title: String,
    val message: String,
    val stratagemId: String? = null,
    val createdAtMs: Long,
    val dedupeKey: String = id,
) {
    /** FAILURE / CONNECTION_LOST / DEPLETED highest, INPUT_OK lowest. */
    val priority: Int
        get() = when (kind) {
            FeedbackKind.FAILURE,
            FeedbackKind.CONNECTION_LOST,
            FeedbackKind.DEPLETED -> 100
            FeedbackKind.READY,
            FeedbackKind.REARM_DONE -> 80
            FeedbackKind.LAST_USE -> 70
            FeedbackKind.CONNECTION_RESTORED -> 60
            FeedbackKind.REARM_STARTED -> 50
            FeedbackKind.UNUSED_REMINDER -> 40
            FeedbackKind.SUCCESS -> 30
            FeedbackKind.INFO -> 20
            FeedbackKind.INPUT_OK -> 10
        }

    /** How long the banner stays up before it expires on its own. */
    val ttlMs: Long
        get() = when (kind) {
            FeedbackKind.INPUT_OK -> 1_200L
            FeedbackKind.SUCCESS -> 2_500L
            FeedbackKind.FAILURE -> 4_000L
            FeedbackKind.READY -> 5_000L
            FeedbackKind.REARM_STARTED -> 4_000L
            FeedbackKind.REARM_DONE -> 6_000L
            FeedbackKind.LAST_USE -> 6_000L
            FeedbackKind.DEPLETED -> 6_000L
            FeedbackKind.CONNECTION_LOST -> 8_000L
            FeedbackKind.CONNECTION_RESTORED -> 4_000L
            FeedbackKind.UNUSED_REMINDER -> 8_000L
            FeedbackKind.INFO -> 4_000L
        }

    val expiresAtMs: Long
        get() = createdAtMs + ttlMs

    fun isExpired(nowMs: Long): Boolean = nowMs >= expiresAtMs
}

/**
 * Bounded, deduplicating queue of currently visible feedback events.
 *
 * Rules:
 * - At most [maxVisible] events are held. When full, a new event is admitted
 *   only if it outranks the weakest held event (lowest priority, oldest on
 *   ties), which is then evicted; otherwise the new event is dropped. This
 *   keeps a burst of INPUT_OK ticks from pushing out a FAILURE.
 * - An event whose [FeedbackEvent.dedupeKey] matches a held event created
 *   within [dedupeWindowMs] merges into it: the held event is replaced by
 *   the newer one (fresh text and TTL) without growing the queue.
 * - Expired events are pruned lazily on every call.
 *
 * Not thread-safe by design: confine calls to one thread (the ViewModel
 * uses the main dispatcher).
 */
class FeedbackQueue(
    private val maxVisible: Int = 3,
    private val dedupeWindowMs: Long = 4_000L,
) {
    private val events = mutableListOf<FeedbackEvent>()

    /**
     * Offer [event] at time [nowMs].
     *
     * Returns true only when the event is newly shown (a fresh dedupe key
     * that was admitted). Returns false when it merged into an existing
     * event or was dropped by the cap — callers use this to vibrate once
     * per genuinely new event, not per repeat.
     */
    fun enqueue(event: FeedbackEvent, nowMs: Long): Boolean {
        if (maxVisible <= 0) return false
        pruneExpired(nowMs)

        val existingIndex = events.indexOfFirst { it.dedupeKey == event.dedupeKey }
        if (existingIndex >= 0) {
            val existing = events[existingIndex]
            if (nowMs - existing.createdAtMs <= dedupeWindowMs) {
                // Same thing again inside the window: refresh in place.
                events[existingIndex] = event
                return false
            }
            // Same key but outside the window: the old banner is stale news,
            // replace it rather than showing both.
            events.removeAt(existingIndex)
        }

        if (events.size >= maxVisible) {
            val victim = events.minWithOrNull(
                compareBy<FeedbackEvent> { it.priority }.thenBy { it.createdAtMs }
            ) ?: return false
            if (event.priority <= victim.priority) return false
            events.remove(victim)
        }

        events.add(event)
        return true
    }

    /**
     * Events to display at [nowMs]: unexpired, highest priority first,
     * oldest first within the same priority.
     */
    fun visible(nowMs: Long): List<FeedbackEvent> {
        pruneExpired(nowMs)
        return events.sortedWith(
            compareByDescending<FeedbackEvent> { it.priority }.thenBy { it.createdAtMs }
        )
    }

    /** Remove the event with [id] (user tapped its close button). */
    fun dismiss(id: String): Boolean = events.removeAll { it.id == id }

    fun clear() {
        events.clear()
    }

    private fun pruneExpired(nowMs: Long) {
        events.removeAll { it.isExpired(nowMs) }
    }
}

/**
 * Distinct vibration waveform per [FeedbackKind], as alternating
 * delay/vibrate durations in milliseconds starting with a delay — the same
 * shape Android's `VibrationEffect.createWaveform` takes, but expressed as
 * plain data so this file stays Android-free. The caller maps it onto the
 * platform API.
 *
 * Shapes are meant to be tellable apart by feel alone:
 * INPUT_OK is a single very short tick, FAILURE a hard double-buzz,
 * READY rises, DEPLETED falls, REARM_DONE is long.
 */
object HapticsPatterns {

    fun patternFor(kind: FeedbackKind): LongArray? = when (kind) {
        FeedbackKind.INPUT_OK -> longArrayOf(0, 20)
        FeedbackKind.SUCCESS -> longArrayOf(0, 40, 40, 70)
        FeedbackKind.FAILURE -> longArrayOf(0, 120, 80, 120)
        FeedbackKind.READY -> longArrayOf(0, 40, 50, 70, 50, 110)
        FeedbackKind.REARM_STARTED -> longArrayOf(0, 60, 60, 60)
        FeedbackKind.REARM_DONE -> longArrayOf(0, 180, 60, 180)
        FeedbackKind.LAST_USE -> longArrayOf(0, 90, 70, 90, 70, 40)
        FeedbackKind.DEPLETED -> longArrayOf(0, 140, 70, 90, 70, 50)
        FeedbackKind.CONNECTION_LOST -> longArrayOf(0, 200, 100, 200)
        FeedbackKind.CONNECTION_RESTORED -> longArrayOf(0, 50, 50, 120)
        FeedbackKind.UNUSED_REMINDER -> longArrayOf(0, 35, 90, 35)
        FeedbackKind.INFO -> longArrayOf(0, 45)
    }
}
