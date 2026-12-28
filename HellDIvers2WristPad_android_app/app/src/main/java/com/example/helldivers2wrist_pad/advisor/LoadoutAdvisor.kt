package com.example.helldivers2wrist_pad.advisor

/**
 * Pure loadout-coverage logic: given the stratagems you are bringing and one
 * you want to try, work out which roles are covered, which gaps open up, and
 * what would compensate. No Android dependencies - unit tested.
 */
object LoadoutAdvisor {

    /** Roles a balanced 4-stratagem loadout is expected to cover somehow. */
    val CORE_ROLES = listOf(
        Role.ANTI_TANK, Role.ANTI_HEAVY, Role.CROWD_CLEAR, Role.AREA_DENIAL,
    )

    data class Coverage(
        /** role -> best strength present (0 = absent) */
        val strengthByRole: Map<Role, Int>,
        /** role -> names providing it, strongest first */
        val providersByRole: Map<Role, List<String>>,
    ) {
        fun strength(role: Role): Int = strengthByRole[role] ?: 0
        /** Core roles with no provider at all. */
        val gaps: List<Role> get() = CORE_ROLES.filter { strength(it) == 0 }
        /** Core roles only covered incidentally (strength 1). */
        val weak: List<Role> get() = CORE_ROLES.filter { strength(it) == 1 }
        /** Simple 0..100 score over core roles, strength 3 = full marks. */
        val score: Int
            get() = (CORE_ROLES.sumOf { minOf(strength(it), 3) } * 100) / (CORE_ROLES.size * 3)
    }

    data class Recommendation(
        val stratagemId: String,
        val name: String,
        val fillsRoles: List<Role>,
        val reason: String,
        val score: Int,
    )

    data class Advice(
        val before: Coverage,
        val after: Coverage,
        /** Roles that were covered before adding the try-stratagem's slot swap and are not now. */
        val newGaps: List<Role>,
        val recommendations: List<Recommendation>,
        val summary: String,
    )

    fun coverage(loadout: List<StratagemRoles>): Coverage {
        val strength = mutableMapOf<Role, Int>()
        val providers = mutableMapOf<Role, MutableList<Pair<String, Int>>>()
        for (s in loadout) for (tag in s.roles) {
            strength[tag.role] = maxOf(strength[tag.role] ?: 0, tag.strength)
            providers.getOrPut(tag.role) { mutableListOf() }.add(s.name to tag.strength)
        }
        return Coverage(
            strengthByRole = Role.entries.associateWith { strength[it] ?: 0 },
            providersByRole = providers.mapValues { (_, v) ->
                v.sortedByDescending { it.second }.map { it.first }
            },
        )
    }

    /**
     * @param current the loadout being considered (typically up to 4, mission
     *   stratagems like Reinforce excluded by caller)
     * @param tryOut the stratagem the user wants to experiment with. If the
     *   loadout is full it is treated as swapping in for the weakest slot,
     *   which is how gaps appear; the caller can also pass a 3-item loadout.
     * @param catalog everything recommendable
     */
    fun advise(
        current: List<StratagemRoles>,
        tryOut: StratagemRoles,
        catalog: List<StratagemRoles>,
        maxRecommendations: Int = 5,
    ): Advice {
        val before = coverage(current)
        val swappedOut = if (current.size >= 4 && current.none { it.id == tryOut.id }) {
            // The slot you would most plausibly give up: lowest total role value.
            current.minByOrNull { s -> s.roles.sumOf { it.strength } }
        } else null
        val afterLoadout = (current - listOfNotNull(swappedOut).toSet()) +
            if (current.any { it.id == tryOut.id }) emptyList() else listOf(tryOut)
        val after = coverage(afterLoadout)

        val newGaps = CORE_ROLES.filter { before.strength(it) > 0 && after.strength(it) == 0 }
        val wanted = (after.gaps + after.weak).distinct()

        val inLoadout = afterLoadout.map { it.id }.toSet()
        val recommendations = catalog
            .filter { it.id !in inLoadout }
            .mapNotNull { candidate ->
                val fills = candidate.roles.filter { it.role in wanted && it.strength >= 2 }
                if (fills.isEmpty()) return@mapNotNull null
                // Prefer filling hard gaps over weak spots, stronger tags, and
                // stratagems that cover several wanted roles at once.
                val score = fills.sumOf { tag ->
                    tag.strength * 10 + if (tag.role in after.gaps) 25 else 5
                } + candidate.roles.count { it.strength >= 2 }
                Recommendation(
                    stratagemId = candidate.id,
                    name = candidate.name,
                    fillsRoles = fills.map { it.role },
                    reason = fills.joinToString("; ") { tag ->
                        val state = if (tag.role in after.gaps) "fills your ${tag.role.displayName} gap"
                        else "strengthens ${tag.role.displayName}"
                        "$state (strength ${tag.strength})"
                    },
                    score = score,
                )
            }
            .sortedByDescending { it.score }
            .take(maxRecommendations)

        val summary = buildString {
            append("Trying ${tryOut.name}")
            if (swappedOut != null) append(" instead of ${swappedOut.name}")
            append(": coverage ${before.score} -> ${after.score}. ")
            when {
                after.gaps.isEmpty() && after.weak.isEmpty() ->
                    append("All core roles covered.")
                after.gaps.isNotEmpty() ->
                    append("Gap: " + after.gaps.joinToString { "${it.displayName} (${it.gapHint})" } + ".")
                else ->
                    append("Thin: " + after.weak.joinToString { it.displayName } + ".")
            }
        }
        return Advice(before, after, newGaps, recommendations, summary)
    }
}
