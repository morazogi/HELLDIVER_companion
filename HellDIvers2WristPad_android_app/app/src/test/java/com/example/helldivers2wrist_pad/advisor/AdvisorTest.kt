package com.example.helldivers2wrist_pad.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdvisorTest {

    private fun s(id: String, vararg roles: Pair<Role, Int>) =
        StratagemRoles(id, id, roles.map { RoleTag(it.first, it.second) }, "test")

    private val eat = s("eat", Role.ANTI_TANK to 3)
    private val mg = s("mg", Role.CROWD_CLEAR to 3, Role.ANTI_HEAVY to 1)
    private val autocannon = s("ac", Role.ANTI_HEAVY to 3, Role.CROWD_CLEAR to 2, Role.ANTI_TANK to 1)
    private val gas = s("gas", Role.AREA_DENIAL to 3, Role.CROWD_CLEAR to 2)
    private val jump = s("jump", Role.MOBILITY to 3)
    private val catalog = listOf(eat, mg, autocannon, gas, jump)

    @Test fun coverageFindsGapsAndScore() {
        val cov = LoadoutAdvisor.coverage(listOf(mg, jump))
        assertTrue(Role.ANTI_TANK in cov.gaps)
        assertTrue(Role.AREA_DENIAL in cov.gaps)
        assertTrue(Role.ANTI_HEAVY in cov.weak)
        assertEquals(3, cov.strength(Role.CROWD_CLEAR))
    }

    @Test fun tryingMobilityInFullLoadoutOpensGapAndRecommendsCompensation() {
        val loadout = listOf(eat, mg, autocannon, gas)
        val advice = LoadoutAdvisor.advise(loadout, jump, catalog)
        // Weakest slot swapped out; a core gap or weak spot must be reported,
        // and recommendations must address it rather than repeat the loadout.
        assertTrue(advice.after.gaps.isNotEmpty() || advice.after.weak.isNotEmpty())
        assertTrue(advice.recommendations.none { it.stratagemId == "jump" })
        assertTrue(advice.summary.contains("jump", ignoreCase = true))
    }

    @Test fun recommendationsFillHardGapsFirst() {
        val advice = LoadoutAdvisor.advise(listOf(mg), jump, catalog)
        assertTrue(advice.recommendations.isNotEmpty())
        assertTrue(advice.recommendations.first().fillsRoles.any {
            it == Role.ANTI_TANK || it == Role.AREA_DENIAL || it == Role.ANTI_HEAVY
        })
    }

    @Test fun usageTrackerCountsAndFindsUnused() {
        var uses = emptyMap<String, Int>()
        uses = UsageTracker.recordUse(uses, "eat")
        uses = UsageTracker.recordUse(uses, "eat")
        uses = UsageTracker.recordUse(uses, "mg")
        assertEquals(2, uses["eat"])
        assertEquals(listOf("gas"), UsageTracker.unused(listOf("eat", "mg", "gas"), uses))
    }

    @Test fun armorMultiplierRules() {
        assertEquals(1.0, Breakpoints.armorMultiplier(6, 4), 0.0)
        assertEquals(0.65, Breakpoints.armorMultiplier(4, 4), 0.0)
        assertEquals(0.0, Breakpoints.armorMultiplier(3, 4), 0.0)
    }

    private fun part(av: Int, durable: Int, hp: Int?, exdr: Int? = null) = EnemyPart(
        enemy = "Charger", faction = "Terminids", part = "Head", hp = hp,
        armorValue = av, durablePercent = durable, fatal = true,
        explosionDamageResistancePercent = exdr,
        confidence = "test", source = "test",
    )

    @Test fun explosionDealsFullDurableAndRespectsExdr() {
        val boom = DamageComponent("explosion", null, 150.0, 150.0, 3, "per_round", "test")
        // AP3 vs AV0, 80% durable: full 150, minus 25% ExDR = 112.5
        assertEquals(112.5, Breakpoints.componentDamage(boom, part(0, 80, 950, 25))!!, 0.001)
    }

    @Test fun unknownDurableDamageIsNotGuessed() {
        val proj = DamageComponent("projectile", null, 650.0, null, 6, "per_round", "test")
        assertNull(Breakpoints.componentDamage(proj, part(4, 75, 1200)))
        // Against a 0% durable part it is computable.
        assertEquals(650.0, Breakpoints.componentDamage(proj, part(4, 0, 1200))!!, 0.001)
    }

    @Test fun estimateReportsCannotPenetrate() {
        val profile = DamageProfile(
            "mg", "Machine Gun", "80 per round", "AP 3",
            listOf(DamageComponent("projectile", null, 80.0, 80.0, 3, "per_round", "test")),
            "parsed",
        )
        val est = Breakpoints.estimate(profile, part(4, 75, 1200))
        assertEquals(0.0, est.damagePerHit!!, 0.0)
        assertNull(est.hitsToBreak)
    }
}
