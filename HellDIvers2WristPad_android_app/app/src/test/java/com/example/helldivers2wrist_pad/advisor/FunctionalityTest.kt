package com.example.helldivers2wrist_pad.advisor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FunctionalityTest {

    private fun roles(id: String, vararg tags: Pair<Role, Int>) =
        StratagemRoles(id, id, tags.map { RoleTag(it.first, it.second) }, "test")

    private fun candidate(
        id: String,
        vararg tags: Pair<Role, Int>,
        cooldownSeconds: Int? = null,
        maxUses: Int? = null,
        isEagle: Boolean = false,
        slot: SlotType = SlotType.OTHER,
    ) = CandidateInput(roles(id, *tags), cooldownSeconds, maxUses, isEagle, slot)

    // ---- ContextAdvisor: weights ----

    @Test fun automatonsDefendHighDifficultyWeights() {
        val w = ContextAdvisor.roleWeights(
            MissionContext(Faction.AUTOMATONS, MissionType.DEFEND, 9),
        )
        assertEquals(1.8, w.weight(Role.ANTI_HEAVY), 0.001)
        assertEquals(1.9, w.weight(Role.ANTI_TANK), 0.001)
        assertEquals(1.7, w.weight(Role.DEFENSE), 0.001)
        assertEquals(1.5, w.weight(Role.AREA_DENIAL), 0.001)
        assertEquals(0.8, w.weight(Role.CROWD_CLEAR), 0.001)
        assertTrue(w.reasons.isNotEmpty())
    }

    @Test fun terminidsRaiseCrowdClearAndDifficultyIsCoerced() {
        val w = ContextAdvisor.roleWeights(MissionContext(Faction.TERMINIDS, difficulty = 99))
        assertEquals(1.6, w.weight(Role.CROWD_CLEAR), 0.001)
        // Difficulty 99 coerces to 10, so the high-difficulty bump applies.
        assertEquals(1.6, w.weight(Role.ANTI_TANK), 0.001)
    }

    // ---- ContextAdvisor: ranking and penalties ----

    @Test fun diminishingReturnsOnCoveredRole() {
        val loadout = listOf(candidate("mg", Role.CROWD_CLEAR to 3))
        val catalog = listOf(
            candidate("eat", Role.ANTI_TANK to 3),
            candidate("ac", Role.ANTI_HEAVY to 3, Role.CROWD_CLEAR to 2, Role.ANTI_TANK to 1),
        )
        val ranked = ContextAdvisor.rankCandidates(
            loadout, catalog, MissionContext(),
        )
        // ac: 30 (anti-heavy) + 3 (crowd, diminished) + 10 (anti-tank) = 43.
        assertEquals("ac", ranked.first().stratagemId)
        assertEquals(43.0, ranked.first().score, 0.001)
        assertTrue(ranked.first().explanations.any { it.contains("diminishing") })
        assertEquals(30.0, ranked[1].score, 0.001)
    }

    @Test fun backpackAndSupportSlotConflictsArePenalised() {
        val loadout = listOf(
            candidate("shield", Role.DEFENSE to 2, slot = SlotType.BACKPACK),
            candidate("mg", Role.CROWD_CLEAR to 3, slot = SlotType.SUPPORT_WEAPON),
        )
        val ranked = ContextAdvisor.rankCandidates(
            loadout,
            listOf(
                candidate("jump", Role.MOBILITY to 3, slot = SlotType.BACKPACK),
                candidate("ac", Role.ANTI_HEAVY to 3, slot = SlotType.SUPPORT_WEAPON),
            ),
            MissionContext(),
        )
        val jump = ranked.first { it.stratagemId == "jump" }
        assertEquals(15.0, jump.score, 0.001) // 30 - 15 conflict
        assertTrue(jump.explanations.any { it.contains("backpack slot conflict") })
        val ac = ranked.first { it.stratagemId == "ac" }
        assertEquals(18.0, ac.score, 0.001) // 30 - 12 conflict
    }

    @Test fun eaglePoolLimitedUsesAndLongCooldownPenalties() {
        val loadout = listOf(
            candidate("eagle_airstrike", Role.AREA_DENIAL to 2, isEagle = true),
            candidate("eagle_cluster", Role.CROWD_CLEAR to 3, isEagle = true),
        )
        val ranked = ContextAdvisor.rankCandidates(
            loadout,
            listOf(
                candidate("eagle_500kg", Role.ANTI_TANK to 3, maxUses = 1, isEagle = true),
                candidate("orbital_laser", Role.ANTI_TANK to 3, cooldownSeconds = 480),
            ),
            MissionContext(),
        )
        val eagle = ranked.first { it.stratagemId == "eagle_500kg" }
        assertEquals(8.0, eagle.score, 0.001) // 30 - 12 one use - 10 crowded pool
        assertTrue(eagle.explanations.any { it.contains("shared Eagle pool") })
        val laser = ranked.first { it.stratagemId == "orbital_laser" }
        assertEquals(5.0, laser.score, 0.001) // 30 - 25 capped cooldown penalty
    }

    @Test fun teammatesCountAtHalfWeight() {
        val catalog = listOf(candidate("rr", Role.ANTI_TANK to 3))
        val solo = ContextAdvisor.rankCandidates(emptyList(), catalog, MissionContext())
        assertEquals(30.0, solo.first().score, 0.001)
        val withTeam = ContextAdvisor.rankCandidates(
            emptyList(), catalog, MissionContext(),
            teammates = listOf(listOf(candidate("eat", Role.ANTI_TANK to 3))),
        )
        // Effective coverage 1.5 -> factor 0.35 -> 10.5.
        assertEquals(10.5, withTeam.first().score, 0.001)
    }

    @Test fun adviseInContextWrapsBaseAdvice() {
        val current = listOf(
            candidate("mg", Role.CROWD_CLEAR to 3),
            candidate("gas", Role.AREA_DENIAL to 3),
        )
        val advice = ContextAdvisor.adviseInContext(
            current,
            candidate("jump", Role.MOBILITY to 3),
            listOf(candidate("eat", Role.ANTI_TANK to 3)),
            MissionContext(Faction.AUTOMATONS, MissionType.ELIMINATE, 8),
        )
        assertTrue(advice.summary.contains("Automatons"))
        assertEquals("eat", advice.ranked.first().stratagemId)
        assertTrue(advice.base.summary.contains("jump", ignoreCase = true))
    }

    // ---- MissionIntel ----

    @Test fun intelReadyNextAndWarnings() {
        val now = 100_000L
        val report = MissionIntel.analyze(
            listOf(
                StratagemState("a", "A", readyAtMs = now + 30_000, timesUsed = 1),
                StratagemState("b", "B", usesLeft = 1, timesUsed = 2),
                StratagemState(
                    "c", "C", readyAtMs = now + 10_000, timesUsed = 1,
                    isEagle = true, rearmReadyAtMs = now + 60_000,
                ),
                StratagemState("d", "D", usesLeft = 0, timesUsed = 3),
                StratagemState("e", "E", timesUsed = 0),
            ),
            nowMs = now,
            missionElapsedMs = 6 * 60 * 1000L,
        )
        assertEquals(listOf("b", "e"), report.readyNow.map { it.id })
        assertEquals("a", report.nextReady?.id)
        assertEquals(30L, report.nextReadyInSec)
        // Eagle rearm dominates its own shorter cooldown.
        assertEquals(60L, report.entries.first { it.id == "c" }.cooldownRemainingSec)
        assertTrue(IntelWarning.LAST_USE in report.entries.first { it.id == "b" }.warnings)
        assertTrue(IntelWarning.DEPLETED in report.entries.first { it.id == "d" }.warnings)
        assertEquals(listOf("e"), report.unusedIds)
        assertTrue(report.reminder!!.contains("E"))
    }

    @Test fun intelReminderWaitsForGracePeriodAndRoundsUp() {
        val now = 0L
        val early = MissionIntel.analyze(
            listOf(StratagemState("e", "E", readyAtMs = 1_500, timesUsed = 0)),
            nowMs = now,
            missionElapsedMs = 60_000L,
        )
        assertNull(early.reminder)
        assertEquals(2L, early.nextReadyInSec) // 1.5s rounds up
        assertTrue(early.readyNow.isEmpty())
    }

    @Test fun intelEmptyAndAllReady() {
        val empty = MissionIntel.analyze(emptyList(), nowMs = 0L)
        assertTrue(empty.entries.isEmpty())
        assertNull(empty.nextReady)
        assertNull(empty.reminder)
    }

    // ---- SessionInsights ----

    private fun session(loadout: List<String>, uses: Map<String, Int>) =
        SessionRecord(startedAtEpochMs = 0L, uses = uses, loadoutIds = loadout)

    @Test fun insightsMostLeastAndRepeatedlyUnused() {
        val history = listOf(
            session(listOf("eat", "mg", "gas"), mapOf("eat" to 2, "mg" to 5)),
            session(listOf("eat", "mg", "gas"), mapOf("mg" to 3)),
            session(listOf("eat", "jump"), mapOf("eat" to 1, "jump" to 2)),
        )
        val insights = SessionInsights.analyze(history)
        assertEquals(3, insights.sessions)
        assertEquals(13, insights.totalCalls)
        assertEquals(13.0 / 3, insights.avgCallsPerSession, 0.001)
        assertEquals("mg", insights.mostUsed?.id)
        assertEquals(8, insights.mostUsed?.totalUses)
        assertEquals(4.0, insights.mostUsed!!.avgUsesPerSessionBrought, 0.001)
        assertEquals("gas", insights.leastUsed?.id)
        assertEquals(listOf("gas"), insights.repeatedlyUnused.map { it.id })
        assertTrue(insights.summaryLines.any { it.contains("Repeatedly unused") })
    }

    @Test fun insightsEmptyHistory() {
        val insights = SessionInsights.analyze(emptyList())
        assertEquals(0, insights.sessions)
        assertNull(insights.mostUsed)
        assertNull(insights.leastUsed)
        assertEquals(listOf("No archived missions yet."), insights.summaryLines)
    }

    // ---- DamageCalc ----

    private fun part(
        hp: Int? = 1000,
        av: Int = 0,
        durable: Int = 0,
        percentToMain: Int? = null,
        fatal: Boolean = false,
        exdr: Int? = null,
    ) = EnemyPart(
        enemy = "Charger", faction = "Terminids", part = "Head", hp = hp,
        armorValue = av, durablePercent = durable, percentToMain = percentToMain,
        fatal = fatal, explosionDamageResistancePercent = exdr,
        confidence = "test", source = "test",
    )

    private fun profile(id: String, vararg components: DamageComponent) =
        DamageProfile(id, id, null, null, components.toList(), "parsed")

    private fun projectile(damage: Double, durable: Double? = damage, ap: Int? = 3) =
        DamageComponent("projectile", null, damage, durable, ap, "per_round", "test")

    @Test fun damageToMainAndHitsToKillViaMain() {
        val report = DamageCalc.evaluate(
            profile("gun", projectile(200.0)),
            part(hp = 1000, percentToMain = 50),
            partExtras = PartExtras(mainHp = 350),
        )
        assertEquals(200.0, report.damagePerHitToPart!!, 0.001)
        assertEquals(100.0, report.damagePerHitToMain!!, 0.001)
        assertEquals(5, report.hitsToBreak)
        assertEquals(4, report.hitsToKillViaMain)
        assertEquals(4, report.hitsToKill)
        assertEquals("main HP via percent-to-main", report.killPath)
    }

    @Test fun fatalPartBreakKills() {
        val report = DamageCalc.evaluate(
            profile("gun", projectile(200.0)),
            part(hp = 600, fatal = true),
        )
        assertEquals(3, report.hitsToBreak)
        assertEquals(3, report.hitsToKill)
        assertEquals("fatal part break", report.killPath)
        assertNull(report.damagePerHitToMain)
    }

    @Test fun overflowSpeedsUpMainKill() {
        val p = part(hp = 1000, percentToMain = 10)
        val gun = profile("gun", projectile(300.0))
        val without = DamageCalc.evaluate(gun, p, PartExtras(mainHp = 200))
        assertEquals(7, without.hitsToKillViaMain) // 30/hit to main
        val with = DamageCalc.evaluate(
            gun, p, PartExtras(mainHp = 200, overflowPercent = 100),
        )
        // Hit 4 breaks the part with 200 overkill, all routed to main.
        assertEquals(4, with.hitsToKillViaMain)
    }

    @Test fun explosionInnerVersusOuterWithExdr() {
        val boom = profile(
            "boom",
            DamageComponent("explosion", null, 999.0, 999.0, 3, "per_round", "test"),
        )
        val p = part(hp = 10_000, durable = 100, exdr = 25)
        val extras = ProfileExtras(explosionInnerDamage = 400.0, explosionOuterDamage = 100.0)
        val inner = DamageCalc.evaluate(boom, p, profileExtras = extras, zone = ExplosionZone.INNER)
        assertEquals(300.0, inner.damagePerHitToPart!!, 0.001) // 400 less 25% ExDR
        val outer = DamageCalc.evaluate(boom, p, profileExtras = extras, zone = ExplosionZone.OUTER)
        assertEquals(75.0, outer.damagePerHitToPart!!, 0.001)
        // Outer requested but not provided: unknown, not guessed.
        val missing = DamageCalc.evaluate(
            boom, p,
            profileExtras = ProfileExtras(explosionInnerDamage = 400.0),
            zone = ExplosionZone.OUTER,
        )
        assertNull(missing.damagePerHitToPart)
    }

    @Test fun pelletsMultiplyProjectileDamage() {
        val report = DamageCalc.evaluate(
            profile("shotgun", projectile(50.0)),
            part(hp = 1000, fatal = true),
            profileExtras = ProfileExtras(pellets = 8),
        )
        assertEquals(400.0, report.damagePerHitToPart!!, 0.001)
        assertEquals(3, report.hitsToKill)
        assertTrue(report.notes.any { it.contains("pellets") })
    }

    @Test fun unknownDurableAndUnknownMainStayNull() {
        val unknownDurable = DamageCalc.evaluate(
            profile("gun", projectile(650.0, durable = null, ap = 6)),
            part(hp = 1200, av = 4, durable = 75),
        )
        assertNull(unknownDurable.damagePerHitToPart)
        assertNull(unknownDurable.hitsToKill)

        val unknownMain = DamageCalc.evaluate(
            profile("gun", projectile(200.0)),
            part(hp = 1000, percentToMain = 50),
        )
        assertEquals(5, unknownMain.hitsToBreak)
        assertNull(unknownMain.hitsToKill)
        assertTrue(unknownMain.notes.any { it.contains("main HP unknown") })
    }

    @Test fun cannotPenetrateAndDpsTtkNeedFireRate() {
        val noPen = DamageCalc.evaluate(
            profile("gun", projectile(80.0, ap = 2)),
            part(hp = 1000, av = 4),
        )
        assertEquals(0.0, noPen.damagePerHitToPart!!, 0.0)
        assertNull(noPen.hitsToBreak)

        val gun = profile("gun", projectile(200.0))
        val p = part(hp = 600, fatal = true)
        val noRate = DamageCalc.evaluate(gun, p)
        assertNull(noRate.dpsToPart)
        assertNull(noRate.ttkSeconds)
        val withRate = DamageCalc.evaluate(
            gun, p, profileExtras = ProfileExtras(fireRateRpm = 600.0),
        )
        assertEquals(2000.0, withRate.dpsToPart!!, 0.001)
        assertEquals(0.2, withRate.ttkSeconds!!, 0.001) // 3 hits, 0.1s apart
    }

    @Test fun comparePicksWinnerAndMargin() {
        val p = part(hp = 1000, fatal = true)
        val comparison = DamageCalc.compare(
            profile("strong", projectile(200.0)),
            profile("weak", projectile(100.0)),
            p,
        )
        assertEquals("strong", comparison.winnerId)
        assertEquals(5, comparison.marginHits)
        assertTrue(comparison.verdict.contains("strong wins"))

        val tie = DamageCalc.compare(
            profile("a", projectile(200.0)),
            profile("b", projectile(200.0)),
            p,
        )
        assertNull(tie.winnerId)
        assertEquals(0, tie.marginHits)

        val unknown = DamageCalc.compare(
            profile("a", projectile(200.0, ap = 6)),
            profile("b", projectile(650.0, durable = null, ap = 6)),
            part(hp = 1200, av = 4, durable = 75, fatal = true),
        )
        assertNull(unknown.winnerId)
        assertTrue(unknown.verdict.contains("Cannot compare"))
    }
}
