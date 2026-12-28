package com.example.helldivers2wrist_pad.advisor

/**
 * Insights over archived [SessionRecord] history: most/least used, stratagems
 * repeatedly brought but never called in, lifetime totals and per-session
 * averages. Pure logic - unit tested.
 */

data class StratagemInsight(
    val id: String,
    val totalUses: Int,
    /** Sessions where it was in the loadout. */
    val sessionsBrought: Int,
    /** Of those, sessions where it was never called in. */
    val sessionsUnused: Int,
) {
    /** Share of brought sessions where it went unused, 0.0..1.0. */
    val unusedRate: Double
        get() = if (sessionsBrought == 0) 0.0 else sessionsUnused.toDouble() / sessionsBrought

    val avgUsesPerSessionBrought: Double
        get() = if (sessionsBrought == 0) 0.0 else totalUses.toDouble() / sessionsBrought
}

data class Insights(
    val sessions: Int,
    val totalCalls: Int,
    val avgCallsPerSession: Double,
    /** Highest lifetime uses; ties broken by id for determinism. */
    val mostUsed: StratagemInsight?,
    /** Lowest uses among stratagems actually brought; ties by unused count. */
    val leastUsed: StratagemInsight?,
    /** Brought in 2+ sessions and unused in at least half of them. */
    val repeatedlyUnused: List<StratagemInsight>,
    /** Every stratagem seen, most used first. */
    val perStratagem: List<StratagemInsight>,
    val summaryLines: List<String>,
)

object SessionInsights {

    fun analyze(
        history: List<SessionRecord>,
        nameOf: (String) -> String = { it },
    ): Insights {
        if (history.isEmpty()) {
            return Insights(
                sessions = 0,
                totalCalls = 0,
                avgCallsPerSession = 0.0,
                mostUsed = null,
                leastUsed = null,
                repeatedlyUnused = emptyList(),
                perStratagem = emptyList(),
                summaryLines = listOf("No archived missions yet."),
            )
        }

        val totals = UsageTracker.lifetimeTotals(history)
        val brought = mutableMapOf<String, Int>()
        val unused = mutableMapOf<String, Int>()
        for (session in history) {
            for (id in session.loadoutIds.distinct()) {
                brought[id] = (brought[id] ?: 0) + 1
                if ((session.uses[id] ?: 0) == 0) unused[id] = (unused[id] ?: 0) + 1
            }
        }

        val ids = totals.keys + brought.keys
        val perStratagem = ids.map { id ->
            StratagemInsight(
                id = id,
                totalUses = totals[id] ?: 0,
                sessionsBrought = brought[id] ?: 0,
                sessionsUnused = unused[id] ?: 0,
            )
        }.sortedWith(
            compareByDescending<StratagemInsight> { it.totalUses }.thenBy { it.id },
        )

        val mostUsed = perStratagem.firstOrNull { it.totalUses > 0 }
        val leastUsed = perStratagem
            .filter { it.sessionsBrought > 0 }
            .minWithOrNull(
                compareBy<StratagemInsight> { it.totalUses }
                    .thenByDescending { it.sessionsUnused }
                    .thenBy { it.id },
            )
        val repeatedlyUnused = perStratagem
            .filter { it.sessionsBrought >= 2 && it.unusedRate >= 0.5 }
            .sortedWith(
                compareByDescending<StratagemInsight> { it.sessionsUnused }.thenBy { it.id },
            )

        val totalCalls = history.sumOf { it.totalUses }
        val avg = totalCalls.toDouble() / history.size
        val summary = buildList {
            add("${history.size} missions, $totalCalls calls, ${"%.1f".format(avg)} per mission.")
            mostUsed?.let {
                add("Most used: ${nameOf(it.id)} x${it.totalUses} " +
                    "(${ "%.1f".format(it.avgUsesPerSessionBrought) }/mission brought).")
            }
            leastUsed?.let {
                if (it.id != mostUsed?.id) {
                    add("Least used: ${nameOf(it.id)} x${it.totalUses}, " +
                        "unused in ${it.sessionsUnused}/${it.sessionsBrought} missions brought.")
                }
            }
            if (repeatedlyUnused.isNotEmpty()) {
                add("Repeatedly unused: " + repeatedlyUnused.joinToString {
                    "${nameOf(it.id)} (${it.sessionsUnused}/${it.sessionsBrought})"
                } + " - consider swapping the slot.")
            }
        }

        return Insights(
            sessions = history.size,
            totalCalls = totalCalls,
            avgCallsPerSession = avg,
            mostUsed = mostUsed,
            leastUsed = leastUsed,
            repeatedlyUnused = repeatedlyUnused,
            perStratagem = perStratagem,
            summaryLines = summary,
        )
    }
}
