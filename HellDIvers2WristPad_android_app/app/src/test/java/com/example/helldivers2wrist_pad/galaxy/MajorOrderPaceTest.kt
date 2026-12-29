package com.example.helldivers2wrist_pad.galaxy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MajorOrderPaceTest {

    private val now = 1_800_000_000_000L
    private val hour = 3_600_000L

    private fun planet(
        index: Int,
        name: String,
        owner: String,
        health: Long,
        maxHealth: Long = 1_000_000L,
    ) = GalaxyPlanet(
        index = index,
        name = name,
        currentOwner = owner,
        health = health,
        maxHealth = maxHealth,
        statistics = GalaxyStatistics(playerCount = 10_000L),
    )

    private fun assignment(
        progress: List<Long>,
        tasks: List<GalaxyTask>,
        expiresInMillis: Long = 36L * hour,
    ) = GalaxyAssignment(
        id = 42L,
        progress = progress,
        title = "MAJOR ORDER",
        tasks = tasks,
        expiration = java.time.Instant.ofEpochMilli(now + expiresInMillis).toString(),
    )

    private val liberateTask = GalaxyTask(
        type = 11,
        values = listOf(1L, 1L, 7L),
        valueTypes = listOf(3, 11, 12),
    )
    private val missionsTask = GalaxyTask(
        type = 7,
        values = listOf(3L, 0L, 1_252_525L, 0L, 0L, 0L, 0L, 0L, 9L),
        valueTypes = listOf(1, 2, 3, 8, 7, 9, 10, 11, 12),
    )

    @Test
    fun decodeObjectivesLabelsAndPercent() {
        val planets = listOf(
            planet(7, "Charbal-VII", "Automaton", health = 967_000L),
            planet(9, "Charon Prime", "Automaton", health = 1_000_000L),
        )
        val objectives = MajorOrderPace.decodeObjectives(
            assignment(listOf(0L, 1_252_525L), listOf(liberateTask, missionsTask)),
            planets,
        )
        assertEquals("Liberate Charbal-VII", objectives[0].label)
        assertEquals(3.3, objectives[0].percent!!, 0.01)
        assertEquals("Complete missions Charon Prime", objectives[1].label)
        assertEquals(100.0, objectives[1].percent!!, 0.01)
        assertTrue(objectives[1].complete)
    }

    @Test
    fun collectingUntilEnoughHistory() {
        val planets = listOf(planet(7, "Charbal-VII", "Automaton", health = 967_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(liberateTask)),
            planets,
            history = listOf(
                GalaxyHistorySample(now - 5L * 60_000L, 42L, listOf(0L), mapOf("7" to 3.0)),
            ),
            nowMillis = now,
        )
        assertEquals(PaceVerdict.COLLECTING, paces[0].verdict)
        assertNull(paces[0].ratePerHour)
        // (100 - 3.3) / 36h needed
        assertEquals(2.686, paces[0].requiredPerHour!!, 0.01)
    }

    @Test
    fun behindPaceWhenRateTooSlow() {
        val planets = listOf(planet(7, "Charbal-VII", "Automaton", health = 967_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(liberateTask)),
            planets,
            history = listOf(
                GalaxyHistorySample(now - 2L * hour, 42L, listOf(0L), mapOf("7" to 3.1)),
            ),
            nowMillis = now,
        )
        // +0.2% over 2h = 0.1%/h, far below the ~2.69%/h required.
        assertEquals(PaceVerdict.BEHIND, paces[0].verdict)
        assertEquals(0.1, paces[0].ratePerHour!!, 0.001)
        assertTrue(paces[0].etaMillis!! > now + 36L * hour)
    }

    @Test
    fun onPaceWhenRateCoversDeadline() {
        val planets = listOf(planet(7, "Charbal-VII", "Automaton", health = 500_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(liberateTask)),
            planets,
            history = listOf(
                GalaxyHistorySample(now - 2L * hour, 42L, listOf(0L), mapOf("7" to 44.0)),
            ),
            nowMillis = now,
        )
        // 50% now, +6% over 2h = 3%/h; need 50/36 = 1.39%/h. ETA ~16.7h.
        assertEquals(PaceVerdict.ON_PACE, paces[0].verdict)
        assertEquals(3.0, paces[0].ratePerHour!!, 0.001)
    }

    @Test
    fun countObjectiveRateAndComplete() {
        val planets = listOf(planet(9, "Charon Prime", "Automaton", health = 1_000_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(600_000L), listOf(missionsTask), expiresInMillis = 10L * hour),
            planets,
            history = listOf(
                GalaxyHistorySample(now - hour, 42L, listOf(500_000L), emptyMap()),
            ),
            nowMillis = now,
        )
        // 100k/h observed, 652,525 left over 10h needs ~65k/h.
        assertEquals(PaceVerdict.ON_PACE, paces[0].verdict)
        assertEquals(100_000.0, paces[0].ratePerHour!!, 0.1)

        val done = MajorOrderPace.assess(
            assignment(listOf(1_252_525L), listOf(missionsTask)),
            planets,
            history = emptyList(),
            nowMillis = now,
        )
        assertEquals(PaceVerdict.COMPLETE, done[0].verdict)
    }

    @Test
    fun expiredAndOverallVerdict() {
        val planets = listOf(planet(7, "Charbal-VII", "Automaton", health = 967_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(liberateTask), expiresInMillis = -hour),
            planets,
            history = emptyList(),
            nowMillis = now,
        )
        assertEquals(PaceVerdict.EXPIRED, paces[0].verdict)
        assertEquals(PaceVerdict.EXPIRED, MajorOrderPace.overallVerdict(paces))
        assertEquals(PaceVerdict.UNKNOWN, MajorOrderPace.overallVerdict(emptyList()))
    }

    @Test
    fun holdHumanPlanetIsOnPace() {
        val holdTask = GalaxyTask(type = 13, values = listOf(1L, 1L, 7L), valueTypes = listOf(3, 11, 12))
        val planets = listOf(planet(7, "Menkent", "Humans", health = 0L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(holdTask)),
            planets,
            history = emptyList(),
            nowMillis = now,
        )
        assertEquals(PaceVerdict.ON_PACE, paces[0].verdict)
    }

    @Test
    fun otherAssignmentHistoryIgnored() {
        val planets = listOf(planet(7, "Charbal-VII", "Automaton", health = 967_000L))
        val paces = MajorOrderPace.assess(
            assignment(listOf(0L), listOf(liberateTask)),
            planets,
            history = listOf(
                GalaxyHistorySample(now - 2L * hour, 999L, listOf(0L), mapOf("7" to 1.0)),
            ),
            nowMillis = now,
        )
        assertEquals(PaceVerdict.COLLECTING, paces[0].verdict)
    }
}
