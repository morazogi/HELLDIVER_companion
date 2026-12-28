package com.example.helldivers2wrist_pad.advisor

import kotlinx.serialization.Serializable

/** One mission's stratagem usage, as recorded by the wrist pad. */
@Serializable
data class SessionRecord(
    val startedAtEpochMs: Long,
    val endedAtEpochMs: Long? = null,
    /** stratagem id -> times successfully called in */
    val uses: Map<String, Int> = emptyMap(),
    /** stratagem ids that were in the loadout */
    val loadoutIds: List<String> = emptyList(),
) {
    val unusedIds: List<String> get() = loadoutIds.filter { (uses[it] ?: 0) == 0 }
    val totalUses: Int get() = uses.values.sum()
}

/** Pure usage-counter logic, kept separate from the ViewModel for testing. */
object UsageTracker {
    fun recordUse(uses: Map<String, Int>, stratagemId: String): Map<String, Int> =
        uses + (stratagemId to ((uses[stratagemId] ?: 0) + 1))

    fun unused(loadoutIds: Collection<String>, uses: Map<String, Int>): List<String> =
        loadoutIds.filter { (uses[it] ?: 0) == 0 }

    /** Lifetime totals across recorded sessions. */
    fun lifetimeTotals(history: List<SessionRecord>): Map<String, Int> =
        history.fold(emptyMap()) { acc, session ->
            session.uses.entries.fold(acc) { a, (id, n) -> a + (id to ((a[id] ?: 0) + n)) }
        }
}
