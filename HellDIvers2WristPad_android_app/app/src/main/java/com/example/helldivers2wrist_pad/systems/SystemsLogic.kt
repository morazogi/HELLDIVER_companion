package com.example.helldivers2wrist_pad.systems

import com.example.helldivers2wrist_pad.advisor.DamageProfile
import com.example.helldivers2wrist_pad.advisor.EnemyPart
import com.example.helldivers2wrist_pad.advisor.Role
import com.example.helldivers2wrist_pad.advisor.StratagemRoles
import com.example.helldivers2wrist_pad.model.Stratagem

/**
 * Pure counting / grouping / filtering for the SYSTEMS data hub.
 * No Android or Compose types here so it can be unit-tested directly.
 * Unknown values stay unknown (null) and are never invented.
 */
object SystemsLogic {

    /** One-line damage summary of a profile: strongest component values. */
    data class DamageSummary(
        val componentCount: Int,
        val maxStandardDamage: Double?,
        val maxDurableDamage: Double?,
        val maxArmorPenetration: Int?,
    ) {
        val hasStructuredData: Boolean get() = componentCount > 0

        /** Explicit text, not colour alone: "DMG 2000 · DUR 2000 · AP6 · 2 components". */
        fun toDisplayText(): String {
            if (!hasStructuredData) return "no structured data"
            val dmg = maxStandardDamage?.let { "DMG ${formatNumber(it)}" } ?: "DMG unknown"
            val dur = maxDurableDamage?.let { "DUR ${formatNumber(it)}" } ?: "DUR unknown"
            val ap = maxArmorPenetration?.let { "AP$it" } ?: "AP unknown"
            val noun = if (componentCount == 1) "component" else "components"
            return "$dmg · $dur · $ap · $componentCount $noun"
        }
    }

    fun damageSummary(profile: DamageProfile?): DamageSummary {
        val components = profile?.components.orEmpty()
        return DamageSummary(
            componentCount = components.size,
            maxStandardDamage = components.maxOfOrNull { it.standardDamage },
            maxDurableDamage = components.mapNotNull { it.durableDamage }.maxOrNull(),
            maxArmorPenetration = components.mapNotNull { it.armorPenetration }.maxOrNull(),
        )
    }

    /** Distinct catalog categories, alphabetical; null/blank categories dropped. */
    fun categories(stratagems: List<Stratagem>): List<String> =
        stratagems.mapNotNull { it.category?.takeIf { c -> c.isNotBlank() } }
            .distinct()
            .sorted()

    /**
     * Search + category filter for the stratagem list. [category] null means
     * all categories. Query matches name, category or id, case-insensitive.
     */
    fun filterStratagems(
        stratagems: List<Stratagem>,
        query: String,
        category: String?,
    ): List<Stratagem> {
        val q = query.trim().lowercase()
        return stratagems
            .filter { category == null || it.category == category }
            .filter {
                q.isEmpty() ||
                    it.name.lowercase().contains(q) ||
                    (it.category?.lowercase()?.contains(q) == true) ||
                    (it.id?.lowercase()?.contains(q) == true)
            }
            .sortedBy { it.name.lowercase() }
    }

    /** Distinct factions present in the enemy data, alphabetical. */
    fun factions(parts: List<EnemyPart>): List<String> =
        parts.map { it.faction }.distinct().sorted()

    data class EnemyGroup(
        val enemy: String,
        val faction: String,
        val parts: List<EnemyPart>,
    )

    /**
     * Group body parts by enemy. [faction] null means all factions.
     * Groups sort by faction then enemy; parts put "Main" first, then
     * fatal parts, then alphabetical, so the important rows lead.
     */
    fun groupEnemies(parts: List<EnemyPart>, faction: String?): List<EnemyGroup> =
        parts
            .filter { faction == null || it.faction == faction }
            .groupBy { it.enemy to it.faction }
            .map { (key, groupParts) ->
                EnemyGroup(
                    enemy = key.first,
                    faction = key.second,
                    parts = groupParts.sortedWith(
                        compareBy<EnemyPart> { it.part != "Main" }
                            .thenBy { !it.fatal }
                            .thenBy { it.part.lowercase() }
                    ),
                )
            }
            .sortedWith(compareBy({ it.faction.lowercase() }, { it.enemy.lowercase() }))

    data class RoleEntry(val id: String, val name: String, val strength: Int)

    data class RoleCoverage(
        val role: Role,
        val entries: List<RoleEntry>,
    ) {
        val count: Int get() = entries.size
    }

    /**
     * Every role (even with zero carriers) with the stratagems carrying it,
     * strongest first, then alphabetical.
     */
    fun roleCoverage(roles: List<StratagemRoles>): List<RoleCoverage> =
        Role.values().map { role ->
            val entries = roles.mapNotNull { stratagemRoles ->
                stratagemRoles.roles.firstOrNull { it.role == role }?.let { tag ->
                    RoleEntry(stratagemRoles.id, stratagemRoles.name, tag.strength)
                }
            }.sortedWith(
                compareByDescending<RoleEntry> { it.strength }
                    .thenBy { it.name.lowercase() }
            )
            RoleCoverage(role, entries)
        }

    /** Strength wording used across SYSTEMS: 3 primary, 2 secondary, 1 incidental. */
    fun strengthLabel(strength: Int): String = when (strength) {
        3 -> "PRIMARY (3)"
        2 -> "SECONDARY (2)"
        1 -> "INCIDENTAL (1)"
        else -> "STRENGTH $strength"
    }

    data class CoverageStats(
        val stratagemCount: Int,
        val profileCount: Int,
        val profilesWithComponents: Int,
        val componentCount: Int,
        val durableKnownCount: Int,
        val armorPenetrationKnownCount: Int,
        val enemyCount: Int,
        val enemyPartCount: Int,
        val factionCount: Int,
        val roleTaggedCount: Int,
        /** Distinct retrieved_at dates across profiles, components and enemy parts. */
        val retrievedDates: List<String>,
        /** Profiles + enemy parts whose source points at helldivers.wiki.gg. */
        val wikiSourcedCount: Int,
        /** parse_status -> profile count, for honest coverage reporting. */
        val parseStatusCounts: Map<String, Int>,
    )

    fun coverage(
        stratagems: List<Stratagem>,
        profiles: List<DamageProfile>,
        parts: List<EnemyPart>,
        roles: List<StratagemRoles>,
    ): CoverageStats {
        val components = profiles.flatMap { it.components }
        val retrieved = (
            profiles.mapNotNull { it.retrievedAt } +
                components.mapNotNull { it.retrievedAt } +
                parts.mapNotNull { it.retrievedAt }
            ).distinct().sorted()
        val wikiSourced =
            profiles.count { it.source?.contains("helldivers.wiki.gg") == true } +
                components.count { it.source?.contains("helldivers.wiki.gg") == true } +
                parts.count { it.source.contains("helldivers.wiki.gg") }
        return CoverageStats(
            stratagemCount = stratagems.size,
            profileCount = profiles.size,
            profilesWithComponents = profiles.count { it.components.isNotEmpty() },
            componentCount = components.size,
            durableKnownCount = components.count { it.durableDamage != null },
            armorPenetrationKnownCount = components.count { it.armorPenetration != null },
            enemyCount = parts.map { it.enemy }.distinct().size,
            enemyPartCount = parts.size,
            factionCount = parts.map { it.faction }.distinct().size,
            roleTaggedCount = roles.size,
            retrievedDates = retrieved,
            wikiSourcedCount = wikiSourced,
            parseStatusCounts = profiles.groupingBy { it.parseStatus }.eachCount()
                .toSortedMap(),
        )
    }

    /** "2000" not "2000.0"; keeps one decimal when the value has one. */
    fun formatNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else "%.1f".format(value)
}
