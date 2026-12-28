package com.example.helldivers2wrist_pad.advisor

import kotlin.math.min

/**
 * Context-aware loadout advice on top of [LoadoutAdvisor]: the same role tags,
 * but role weights shift with faction / mission type / difficulty, and
 * candidates are penalised for long cooldowns, limited uses, a crowded shared
 * Eagle pool, backpack / support-weapon slot conflicts and diminishing
 * returns on roles already covered (teammates count at half weight).
 * Pure logic, no Android dependencies - unit tested.
 *
 * Coordinator wiring note: [CandidateInput] is deliberately decoupled from the
 * stratagem catalog model. When richer per-stratagem data lands (slot, exact
 * cooldown/uses), map it into [CandidateInput] at the call site; nothing here
 * reads asset JSON directly.
 */

enum class Faction(val displayName: String) {
    TERMINIDS("Terminids"),
    AUTOMATONS("Automatons"),
    ILLUMINATE("Illuminate"),
    ANY("Any"),
}

enum class MissionType(val displayName: String) {
    ELIMINATE("Eliminate"),
    DEFEND("Defend"),
    RETRIEVE("Retrieve"),
    DESTROY_STRUCTURES("Destroy Structures"),
    ESCORT("Escort"),
    BLITZ("Blitz"),
    ERADICATE("Eradicate"),
    GENERAL("General"),
}

data class MissionContext(
    val faction: Faction = Faction.ANY,
    val mission: MissionType = MissionType.GENERAL,
    /** 1..10, coerced into range. */
    val difficulty: Int = 5,
) {
    val level: Int get() = difficulty.coerceIn(1, 10)
}

/** Equipment slot a stratagem competes for; you can only carry one of each. */
enum class SlotType { SUPPORT_WEAPON, BACKPACK, OTHER }

/**
 * Everything the context advisor needs about one stratagem. Null cooldown /
 * maxUses mean "unknown / unlimited" respectively for maxUses, and "unknown"
 * for cooldownSeconds (unknown is never penalised, only noted).
 */
data class CandidateInput(
    val roles: StratagemRoles,
    val cooldownSeconds: Int? = null,
    /** null = unlimited uses. */
    val maxUses: Int? = null,
    val isEagle: Boolean = false,
    val slot: SlotType = SlotType.OTHER,
) {
    val id: String get() = roles.id
    val name: String get() = roles.name
}

object ContextAdvisor {

    data class RoleWeights(
        val weights: Map<Role, Double>,
        /** Human-readable reasons for every weight that differs from 1.0. */
        val reasons: List<String>,
    ) {
        fun weight(role: Role): Double = weights[role] ?: 1.0
    }

    data class ScoredCandidate(
        val stratagemId: String,
        val name: String,
        val score: Double,
        val fillsRoles: List<Role>,
        /** Bonuses and penalties, in the order they were applied. */
        val explanations: List<String>,
    )

    data class ContextAdvice(
        val context: MissionContext,
        val weights: RoleWeights,
        /** The underlying context-free advice, unchanged. */
        val base: LoadoutAdvisor.Advice,
        /** Context-ranked compensation picks for the post-swap loadout. */
        val ranked: List<ScoredCandidate>,
        val summary: String,
    )

    /** Role weights for a context; 1.0 is neutral. */
    fun roleWeights(context: MissionContext): RoleWeights {
        val weights = Role.entries.associateWith { 1.0 }.toMutableMap()
        val reasons = mutableListOf<String>()
        fun bump(role: Role, delta: Double, why: String) {
            weights[role] = (weights[role] ?: 1.0) + delta
            reasons += "${role.displayName} ${if (delta >= 0) "+" else ""}${"%.2f".format(delta)}: $why"
        }

        when (context.faction) {
            Faction.AUTOMATONS -> {
                bump(Role.ANTI_HEAVY, 0.6, "Automatons field many armored mediums")
                bump(Role.ANTI_TANK, 0.5, "hulks/tanks punish a loadout with no anti-tank")
                bump(Role.CROWD_CLEAR, -0.2, "Automaton chaff is thinner than Terminid swarms")
            }
            Faction.TERMINIDS -> {
                bump(Role.CROWD_CLEAR, 0.6, "Terminid swarms overrun slow clear")
                bump(Role.AREA_DENIAL, 0.3, "breaches need holding")
                bump(Role.ANTI_TANK, 0.2, "chargers/titans still show up")
            }
            Faction.ILLUMINATE -> {
                bump(Role.CROWD_CLEAR, 0.4, "voteless hordes plus overseers")
                bump(Role.ANTI_HEAVY, 0.3, "overseers/harvesters are armored")
                bump(Role.MOBILITY, 0.2, "repositioning under warp-ship pressure")
            }
            Faction.ANY -> Unit
        }

        when (context.mission) {
            MissionType.DEFEND -> {
                bump(Role.DEFENSE, 0.7, "holding an objective is the whole mission")
                bump(Role.AREA_DENIAL, 0.5, "choke points decide a defense")
                bump(Role.SUPPORT, 0.2, "long static fight burns ammo")
            }
            MissionType.ELIMINATE -> {
                bump(Role.ANTI_TANK, 0.5, "the target is a heavy")
                bump(Role.ANTI_HEAVY, 0.3, "escorts are armored too")
            }
            MissionType.ERADICATE -> {
                bump(Role.CROWD_CLEAR, 0.5, "kill count is the objective")
                bump(Role.AREA_DENIAL, 0.4, "waves funnel into the arena")
                bump(Role.DEFENSE, 0.3, "you hold one patch of ground")
            }
            MissionType.DESTROY_STRUCTURES -> {
                bump(Role.ANTI_TANK, 0.4, "structures need heavy damage")
                bump(Role.UTILITY, 0.2, "objective tools speed the job")
            }
            MissionType.RETRIEVE -> {
                bump(Role.MOBILITY, 0.5, "carry-and-run favors movement")
                bump(Role.UTILITY, 0.3, "stun/smoke breaks contact")
            }
            MissionType.ESCORT -> {
                bump(Role.DEFENSE, 0.4, "protecting a moving objective")
                bump(Role.CROWD_CLEAR, 0.3, "chaff targets the escort")
                bump(Role.SUPPORT, 0.2, "sustained fighting on the move")
            }
            MissionType.BLITZ -> {
                bump(Role.MOBILITY, 0.4, "the clock is the enemy")
                bump(Role.AREA_DENIAL, 0.2, "clear a nest and move on")
            }
            MissionType.GENERAL -> Unit
        }

        when {
            context.level >= 8 -> {
                bump(Role.ANTI_TANK, 0.4, "difficulty ${context.level} spawns heavies constantly")
                bump(Role.SUPPORT, 0.3, "difficulty ${context.level} burns resupply")
                bump(Role.ANTI_HEAVY, 0.2, "more armored mediums at difficulty ${context.level}")
            }
            context.level >= 6 -> {
                bump(Role.ANTI_TANK, 0.2, "heavies are regular at difficulty ${context.level}")
                bump(Role.SUPPORT, 0.15, "ammo pressure at difficulty ${context.level}")
            }
            else -> Unit
        }

        return RoleWeights(weights, reasons)
    }

    /**
     * Effective coverage of a role: your own best strength plus half of the
     * best teammate strength, capped at 3. Teammates help, but you cannot
     * count on their cooldowns being up when you need them.
     */
    fun effectiveStrength(
        role: Role,
        loadout: List<CandidateInput>,
        teammates: List<List<CandidateInput>> = emptyList(),
    ): Double {
        fun best(items: List<CandidateInput>): Int =
            items.flatMap { it.roles.roles }.filter { it.role == role }
                .maxOfOrNull { it.strength } ?: 0
        val own = best(loadout)
        val team = teammates.maxOfOrNull { best(it) } ?: 0
        return min(3.0, own + 0.5 * team)
    }

    /** Marginal value factor for adding more of an already-covered role. */
    private fun diminishingFactor(effective: Double): Double = when {
        effective <= 0.0 -> 1.0
        effective < 1.5 -> 0.6
        effective < 2.5 -> 0.35
        else -> 0.15
    }

    /**
     * Rank catalog candidates as additions to [loadout] in [context].
     * Candidates already in the loadout are excluded. Every bonus and penalty
     * is explained in [ScoredCandidate.explanations].
     */
    fun rankCandidates(
        loadout: List<CandidateInput>,
        catalog: List<CandidateInput>,
        context: MissionContext,
        teammates: List<List<CandidateInput>> = emptyList(),
        limit: Int = 5,
    ): List<ScoredCandidate> {
        val weights = roleWeights(context)
        val inLoadout = loadout.map { it.id }.toSet()
        val eagleCount = loadout.count { it.isEagle }
        val backpackHolder = loadout.firstOrNull { it.slot == SlotType.BACKPACK }
        val supportHolder = loadout.firstOrNull { it.slot == SlotType.SUPPORT_WEAPON }

        return catalog
            .filter { it.id !in inLoadout }
            .map { candidate ->
                val explanations = mutableListOf<String>()
                var score = 0.0
                val fills = mutableListOf<Role>()

                for (tag in candidate.roles.roles) {
                    val effective = effectiveStrength(tag.role, loadout, teammates)
                    val factor = diminishingFactor(effective)
                    val points = weights.weight(tag.role) * tag.strength * factor * 10.0
                    score += points
                    if (effective < 2.0 && tag.strength >= 2) fills += tag.role
                    val weightNote = if (weights.weight(tag.role) != 1.0) {
                        " (context weight ${"%.2f".format(weights.weight(tag.role))})"
                    } else ""
                    explanations += if (factor < 1.0) {
                        "${tag.role.displayName} ${tag.strength}$weightNote: " +
                            "+${"%.1f".format(points)} after diminishing returns " +
                            "(already covered at ${"%.1f".format(effective)})"
                    } else {
                        "${tag.role.displayName} ${tag.strength}$weightNote: " +
                            "+${"%.1f".format(points)} fills an open role"
                    }
                }

                val cooldown = candidate.cooldownSeconds
                when {
                    cooldown == null ->
                        explanations += "cooldown unknown: not penalised"
                    cooldown > 120 -> {
                        val penalty = min(25.0, (cooldown - 120) / 12.0)
                        score -= penalty
                        explanations += "long cooldown ${cooldown}s: -${"%.1f".format(penalty)}"
                    }
                }

                val uses = candidate.maxUses
                if (uses != null) {
                    val penalty = when (uses) {
                        1 -> 12.0
                        2 -> 7.0
                        3 -> 4.0
                        4 -> 2.0
                        else -> 0.0
                    }
                    if (penalty > 0.0) {
                        score -= penalty
                        explanations += "only $uses use${if (uses == 1) "" else "s"} per rearm/resupply cycle: " +
                            "-${"%.1f".format(penalty)}"
                    }
                }

                if (candidate.isEagle && eagleCount > 0) {
                    val penalty = if (eagleCount >= 2) 10.0 else 4.0
                    score -= penalty
                    explanations += "shared Eagle pool already has $eagleCount Eagle stratagem" +
                        "${if (eagleCount == 1) "" else "s"}; one rearm locks them all: " +
                        "-${"%.1f".format(penalty)}"
                }

                if (candidate.slot == SlotType.BACKPACK && backpackHolder != null) {
                    score -= 15.0
                    explanations += "backpack slot conflict with ${backpackHolder.name}: -15.0"
                }
                if (candidate.slot == SlotType.SUPPORT_WEAPON && supportHolder != null) {
                    score -= 12.0
                    explanations += "support-weapon slot conflict with ${supportHolder.name}: -12.0"
                }

                ScoredCandidate(candidate.id, candidate.name, score, fills.distinct(), explanations)
            }
            .sortedWith(compareByDescending<ScoredCandidate> { it.score }.thenBy { it.name })
            .take(limit)
    }

    /**
     * Full context advice: wraps [LoadoutAdvisor.advise] unchanged, then ranks
     * compensation picks for the resulting loadout with context weights and
     * cooldown/uses/slot penalties.
     */
    fun adviseInContext(
        current: List<CandidateInput>,
        tryOut: CandidateInput,
        catalog: List<CandidateInput>,
        context: MissionContext,
        teammates: List<List<CandidateInput>> = emptyList(),
        limit: Int = 5,
    ): ContextAdvice {
        val base = LoadoutAdvisor.advise(
            current.map { it.roles }, tryOut.roles, catalog.map { it.roles },
        )
        // Mirror LoadoutAdvisor's swap so ranking sees the same loadout.
        val swappedOut = if (current.size >= 4 && current.none { it.id == tryOut.id }) {
            current.minByOrNull { s -> s.roles.roles.sumOf { it.strength } }
        } else null
        val afterLoadout = (current - listOfNotNull(swappedOut).toSet()) +
            if (current.any { it.id == tryOut.id }) emptyList() else listOf(tryOut)
        val ranked = rankCandidates(afterLoadout, catalog, context, teammates, limit)
        val weights = roleWeights(context)
        val topRoles = weights.weights.entries
            .filter { it.value > 1.0 }
            .sortedByDescending { it.value }
            .take(3)
            .joinToString { it.key.displayName }
        val summary = buildString {
            append(base.summary)
            append(" Context: ${context.faction.displayName}, ${context.mission.displayName}, " +
                "difficulty ${context.level}.")
            if (topRoles.isNotEmpty()) append(" Prioritised: $topRoles.")
            ranked.firstOrNull()?.let {
                append(" Best compensation: ${it.name} (${"%.1f".format(it.score)}).")
            }
        }
        return ContextAdvice(context, weights, base, ranked, summary)
    }
}
