package com.example.helldivers2wrist_pad.galaxy

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure-logic and decoding tests for the galactic map. The JSON fixtures are
 * hand-written examples matching the documented V1 schema, not captured
 * live data.
 */
class GalaxyTest {

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        coerceInputValues = true
    }

    private fun planet(
        name: String = "Test Prime",
        owner: String = "Terminids",
        health: Long = 250_000L,
        maxHealth: Long = 1_000_000L,
        players: Long = 0L,
        event: GalaxyPlanetEvent? = null,
    ) = GalaxyPlanet(
        index = 1,
        name = name,
        sector = "Test Sector",
        health = health,
        maxHealth = maxHealth,
        currentOwner = owner,
        event = event,
        statistics = GalaxyStatistics(playerCount = players),
    )

    @Test fun enemyPlanetLiberationIsOneMinusHealthFraction() {
        // 250k of 1M health left -> 75% liberated.
        assertEquals(75.0, GalaxyLogic.liberationPercent(planet())!!, 0.001)
        assertEquals("LIBERATION", GalaxyLogic.progressLabel(planet()))
    }

    @Test fun humanPlanetWithoutEventIsFullyLiberated() {
        val human = planet(owner = "Humans", health = 1_000_000L)
        assertEquals(100.0, GalaxyLogic.liberationPercent(human)!!, 0.001)
        assertEquals("LIBERATED", GalaxyLogic.progressLabel(human))
    }

    @Test fun defenceEventUsesEventHealth() {
        val defending = planet(
            owner = "Humans",
            event = GalaxyPlanetEvent(
                faction = "Automaton",
                health = 400_000L,
                maxHealth = 1_000_000L,
                endTime = "2026-12-30T00:00:00Z",
            ),
        )
        assertEquals(40.0, GalaxyLogic.liberationPercent(defending)!!, 0.001)
        assertEquals("DEFENCE", GalaxyLogic.progressLabel(defending))
        assertTrue(GalaxyLogic.isActive(defending))
    }

    @Test fun missingHealthNumbersAreUnknownNotInvented() {
        assertNull(GalaxyLogic.liberationPercent(planet(maxHealth = 0L)))
        assertEquals("unknown", GalaxyLogic.formatPercent(null))
        val brokenEvent = planet(
            owner = "Humans",
            event = GalaxyPlanetEvent(health = 5L, maxHealth = 0L),
        )
        assertNull(GalaxyLogic.liberationPercent(brokenEvent))
    }

    @Test fun activityAndSorting() {
        val quiet = planet(name = "Quiet", players = 0L)
        val busy = planet(name = "Busy", players = 12_000L)
        val eventOnly = planet(
            name = "Eventful",
            players = 0L,
            event = GalaxyPlanetEvent(health = 1L, maxHealth = 2L),
        )
        assertFalse(GalaxyLogic.isActive(quiet))
        assertTrue(GalaxyLogic.isActive(busy))
        val sorted = GalaxyLogic.sortedByActivity(listOf(quiet, eventOnly, busy))
        assertEquals(listOf("Busy", "Eventful", "Quiet"), sorted.map { it.name })
    }

    @Test fun factionNormalisationAndFilters() {
        assertEquals("automatons", GalaxyLogic.factionKey("Automaton"))
        assertEquals("automatons", GalaxyLogic.factionKey(" automatons "))
        assertEquals("unknown", GalaxyLogic.factionKey(""))
        assertEquals("Automatons", GalaxyLogic.factionDisplayName("Automaton"))
        assertEquals("unknown", GalaxyLogic.factionDisplayName(""))

        val bots = planet(name = "Bot World", owner = "Automaton", players = 5L)
        val bugs = planet(name = "Bug World", owner = "Terminids", players = 0L)
        assertTrue(GalaxyFilter.AUTOMATONS.matches(bots))
        assertFalse(GalaxyFilter.AUTOMATONS.matches(bugs))
        assertTrue(GalaxyFilter.ACTIVE.matches(bots))
        assertFalse(GalaxyFilter.ACTIVE.matches(bugs))
    }

    @Test fun searchMatchesNameAndSector() {
        val planets = listOf(
            planet(name = "Malevelon Creek", owner = "Automaton"),
            planet(name = "Choohe", owner = "Automaton"),
        )
        val byName = GalaxyLogic.filterPlanets(planets, GalaxyFilter.ALL, "creek")
        assertEquals(listOf("Malevelon Creek"), byName.map { it.name })
        val bySector = GalaxyLogic.filterPlanets(planets, GalaxyFilter.ALL, "test sector")
        assertEquals(2, bySector.size)
        val none = GalaxyLogic.filterPlanets(planets, GalaxyFilter.TERMINIDS, "")
        assertTrue(none.isEmpty())
    }

    @Test fun remainingTimeFormatting() {
        val now = GalaxyLogic.parseIsoMillis("2026-12-28T00:00:00Z")!!
        assertEquals("2d 00h", GalaxyLogic.formatRemaining("2026-12-30T00:00:00Z", now))
        assertEquals("05h 12m", GalaxyLogic.formatRemaining("2026-12-28T05:12:00Z", now))
        assertEquals("12m", GalaxyLogic.formatRemaining("2026-12-28T00:12:00Z", now))
        assertEquals("EXPIRED", GalaxyLogic.formatRemaining("2026-12-27T00:00:00Z", now))
        assertEquals("unknown", GalaxyLogic.formatRemaining("not-a-date", now))
        assertEquals("unknown", GalaxyLogic.formatRemaining("", now))
    }

    @Test fun countFormatting() {
        assertEquals("0", GalaxyLogic.formatCount(0L))
        assertEquals("999", GalaxyLogic.formatCount(999L))
        assertEquals("12,345", GalaxyLogic.formatCount(12_345L))
        assertEquals("1,000,000", GalaxyLogic.formatCount(1_000_000L))
    }

    @Test fun decodesPlanetJsonWithUnknownKeysAndMissingFields() {
        val text = """
            [
              {
                "index": 42,
                "name": "Example Prime",
                "sector": "Example Sector",
                "biome": {"name": "Jungle", "description": "Wet.", "futureField": true},
                "hazards": [{"name": "Ion Storms", "description": "No stratagems."}],
                "position": {"x": 0.25, "y": -0.5},
                "waypoints": [1, 2, 3],
                "maxHealth": 1000000,
                "health": 500000,
                "disabled": false,
                "initialOwner": "Humans",
                "currentOwner": "Automaton",
                "regenPerSecond": 12.5,
                "event": null,
                "statistics": {"playerCount": 777, "missionsWon": 10},
                "attacking": [],
                "regions": [
                  {"name": "Capital", "description": "", "health": 100,
                   "maxHealth": 1000, "size": 3, "regenPerSecond": 1.0,
                   "activePlayers": 55}
                ],
                "brandNewApiField": {"nested": [1, 2, 3]}
              },
              {"index": 43, "name": "Sparse Planet"}
            ]
        """.trimIndent()
        val planets = json.decodeFromString<List<GalaxyPlanet>>(text)
        assertEquals(2, planets.size)
        val first = planets[0]
        assertEquals("Example Prime", first.name)
        assertEquals("Jungle", first.biome?.name)
        assertEquals(777L, first.statistics.playerCount)
        assertEquals(50.0, GalaxyLogic.liberationPercent(first)!!, 0.001)
        assertEquals(1, first.regions.size)
        // Sparse entry degrades to defaults instead of failing the decode.
        val sparse = planets[1]
        assertEquals("", sparse.currentOwner)
        assertNull(GalaxyLogic.liberationPercent(sparse))
        assertFalse(GalaxyLogic.isActive(sparse))
    }

    @Test fun decodesAssignmentJsonWithoutDecodingTasks() {
        val text = """
            [
              {
                "id": 9001,
                "progress": [12345, 678],
                "title": "Example Order",
                "briefing": "Do the thing.",
                "description": "Longer text.",
                "tasks": [{"type": 3, "values": [1, 2], "valueTypes": [1, 2]}],
                "reward": {"type": 1, "amount": 55},
                "expiration": "2026-12-31T00:00:00Z",
                "flags": 0,
                "unknownFutureField": "ignored"
              }
            ]
        """.trimIndent()
        val assignments = json.decodeFromString<List<GalaxyAssignment>>(text)
        assertEquals(1, assignments.size)
        assertEquals("Example Order", assignments[0].title)
        assertEquals(listOf(12345L, 678L), assignments[0].progress)
        assertEquals(55L, assignments[0].reward?.amount)
        assertEquals(1, assignments[0].tasks.size)
    }
}
