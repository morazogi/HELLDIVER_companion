package com.example.helldivers2wrist_pad.systems

import com.example.helldivers2wrist_pad.advisor.DamageComponent
import com.example.helldivers2wrist_pad.advisor.DamageProfile
import com.example.helldivers2wrist_pad.advisor.EnemyPart
import com.example.helldivers2wrist_pad.advisor.Role
import com.example.helldivers2wrist_pad.advisor.RoleTag
import com.example.helldivers2wrist_pad.advisor.StratagemRoles
import com.example.helldivers2wrist_pad.model.Stratagem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemsLogicTest {

    private fun component(
        standard: Double,
        durable: Double? = null,
        ap: Int? = null,
        retrievedAt: String? = null,
        source: String? = null,
    ) = DamageComponent(
        kind = "projectile",
        standardDamage = standard,
        durableDamage = durable,
        armorPenetration = ap,
        per = "per_round",
        confidence = "test",
        source = source,
        retrievedAt = retrievedAt,
    )

    private fun profile(
        id: String,
        components: List<DamageComponent> = emptyList(),
        parseStatus: String = "parsed",
        retrievedAt: String? = null,
        source: String? = null,
    ) = DamageProfile(
        id = id,
        name = id,
        components = components,
        parseStatus = parseStatus,
        source = source,
        retrievedAt = retrievedAt,
    )

    private fun part(
        enemy: String,
        faction: String,
        part: String,
        fatal: Boolean = false,
        retrievedAt: String? = null,
    ) = EnemyPart(
        enemy = enemy,
        faction = faction,
        part = part,
        hp = 100,
        armorValue = 2,
        durablePercent = 50,
        fatal = fatal,
        confidence = "test",
        source = "https://helldivers.wiki.gg/wiki/$enemy",
        retrievedAt = retrievedAt,
    )

    @Test fun damageSummaryTakesStrongestComponentValues() {
        val summary = SystemsLogic.damageSummary(
            profile(
                "eat",
                listOf(
                    component(2000.0, durable = 2000.0, ap = 6),
                    component(150.0, durable = null, ap = 3),
                ),
            )
        )
        assertEquals(2, summary.componentCount)
        assertEquals(2000.0, summary.maxStandardDamage!!, 0.0)
        assertEquals(2000.0, summary.maxDurableDamage!!, 0.0)
        assertEquals(6, summary.maxArmorPenetration)
        assertTrue(summary.hasStructuredData)
        assertEquals("DMG 2000 · DUR 2000 · AP6 · 2 components", summary.toDisplayText())
    }

    @Test fun damageSummaryKeepsUnknownDurableUnknown() {
        val summary = SystemsLogic.damageSummary(
            profile("mg", listOf(component(90.0, durable = null, ap = 2)))
        )
        assertNull(summary.maxDurableDamage)
        assertEquals("DMG 90 · DUR unknown · AP2 · 1 component", summary.toDisplayText())
    }

    @Test fun damageSummaryWithoutComponentsIsExplicit() {
        val empty = SystemsLogic.damageSummary(profile("jump_pack", parseStatus = "no_damage"))
        assertFalse(empty.hasStructuredData)
        assertEquals("no structured data", empty.toDisplayText())
        val missing = SystemsLogic.damageSummary(null)
        assertEquals("no structured data", missing.toDisplayText())
    }

    @Test fun filterStratagemsSearchesAndFiltersByCategory() {
        val all = listOf(
            Stratagem(id = "eat", name = "Expendable Anti-Tank", category = "Support Weapons", sequence = emptyList()),
            Stratagem(id = "eagle_500kg", name = "Eagle 500kg Bomb", category = "Eagle Strikes", sequence = emptyList()),
            Stratagem(id = "mg", name = "Machine Gun", category = "Support Weapons", sequence = emptyList()),
        )
        assertEquals(
            listOf("Eagle Strikes", "Support Weapons"),
            SystemsLogic.categories(all),
        )
        assertEquals(
            listOf("Expendable Anti-Tank", "Machine Gun"),
            SystemsLogic.filterStratagems(all, "", "Support Weapons").map { it.name },
        )
        assertEquals(
            listOf("Eagle 500kg Bomb"),
            SystemsLogic.filterStratagems(all, "500KG", null).map { it.name },
        )
        assertEquals(
            listOf("Expendable Anti-Tank"),
            SystemsLogic.filterStratagems(all, "eat", null).map { it.name },
        )
        assertTrue(SystemsLogic.filterStratagems(all, "zzz", null).isEmpty())
    }

    @Test fun groupEnemiesFiltersFactionAndOrdersParts() {
        val parts = listOf(
            part("Charger", "Terminids", "Leg"),
            part("Charger", "Terminids", "Head", fatal = true),
            part("Charger", "Terminids", "Main", fatal = true),
            part("Hulk", "Automatons", "Main", fatal = true),
        )
        assertEquals(listOf("Automatons", "Terminids"), SystemsLogic.factions(parts))
        val terminids = SystemsLogic.groupEnemies(parts, "Terminids")
        assertEquals(1, terminids.size)
        assertEquals(
            listOf("Main", "Head", "Leg"),
            terminids.single().parts.map { it.part },
        )
        val all = SystemsLogic.groupEnemies(parts, null)
        assertEquals(listOf("Hulk", "Charger"), all.map { it.enemy })
    }

    @Test fun roleCoverageIncludesEveryRoleStrongestFirst() {
        val roles = listOf(
            StratagemRoles(
                "eat", "Expendable Anti-Tank",
                listOf(RoleTag(Role.ANTI_TANK, 3)), "test",
            ),
            StratagemRoles(
                "autocannon", "Autocannon",
                listOf(RoleTag(Role.ANTI_TANK, 2), RoleTag(Role.ANTI_HEAVY, 3)), "test",
            ),
        )
        val coverage = SystemsLogic.roleCoverage(roles)
        assertEquals(Role.values().size, coverage.size)
        val antiTank = coverage.single { it.role == Role.ANTI_TANK }
        assertEquals(2, antiTank.count)
        assertEquals(
            listOf("Expendable Anti-Tank", "Autocannon"),
            antiTank.entries.map { it.name },
        )
        assertEquals(0, coverage.single { it.role == Role.MOBILITY }.count)
        assertEquals("PRIMARY (3)", SystemsLogic.strengthLabel(3))
        assertEquals("INCIDENTAL (1)", SystemsLogic.strengthLabel(1))
    }

    @Test fun coverageCountsLoadedDataAndRetrievedDates() {
        val profiles = listOf(
            profile(
                "eat",
                listOf(
                    component(
                        2000.0, durable = 2000.0, ap = 6,
                        retrievedAt = "2026-12-28",
                        source = "https://helldivers.wiki.gg/wiki/Module:Decodedata-Attacks/data.json",
                    ),
                    component(150.0),
                ),
                retrievedAt = "2026-12-28",
            ),
            profile("jump_pack", parseStatus = "no_damage"),
        )
        val parts = listOf(
            part("Charger", "Terminids", "Main", fatal = true, retrievedAt = "2026-12-28"),
            part("Charger", "Terminids", "Head", fatal = true, retrievedAt = "2026-12-28"),
            part("Hulk", "Automatons", "Main", fatal = true, retrievedAt = "2026-12-27"),
        )
        val stats = SystemsLogic.coverage(
            stratagems = listOf(
                Stratagem(id = "eat", name = "EAT", category = "Support Weapons", sequence = emptyList()),
                Stratagem(id = "jump_pack", name = "Jump Pack", category = "Backpacks", sequence = emptyList()),
            ),
            profiles = profiles,
            parts = parts,
            roles = listOf(StratagemRoles("eat", "EAT", emptyList(), "test")),
        )
        assertEquals(2, stats.stratagemCount)
        assertEquals(2, stats.profileCount)
        assertEquals(1, stats.profilesWithComponents)
        assertEquals(2, stats.componentCount)
        assertEquals(1, stats.durableKnownCount)
        assertEquals(1, stats.armorPenetrationKnownCount)
        assertEquals(2, stats.enemyCount)
        assertEquals(3, stats.enemyPartCount)
        assertEquals(2, stats.factionCount)
        assertEquals(1, stats.roleTaggedCount)
        assertEquals(listOf("2026-12-27", "2026-12-28"), stats.retrievedDates)
        // 1 wiki component + 3 wiki enemy parts; profile-level source is null here.
        assertEquals(4, stats.wikiSourcedCount)
        assertEquals(mapOf("no_damage" to 1, "parsed" to 1), stats.parseStatusCounts)
    }

    @Test fun formatNumberDropsTrailingZeroOnly() {
        assertEquals("2000", SystemsLogic.formatNumber(2000.0))
        assertEquals("62.5", SystemsLogic.formatNumber(62.5))
    }
}
