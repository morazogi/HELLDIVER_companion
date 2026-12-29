package com.example.helldivers2wrist_pad.galaxy

import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.max

/**
 * Models for the community Helldivers 2 API (api.helldivers2.dev, V1).
 *
 * This is an unofficial, community-run API, so the schema can change without
 * notice. Every field therefore has a default and decoding uses
 * ignoreUnknownKeys: a missing/renamed field degrades to "unknown" in the UI
 * instead of crashing the screen. See DATA_SOURCES.md.
 */

@Serializable
data class GalaxyBiome(
    val name: String = "",
    val description: String = "",
)

@Serializable
data class GalaxyHazard(
    val name: String = "",
    val description: String = "",
)

@Serializable
data class GalaxyPosition(
    val x: Double = 0.0,
    val y: Double = 0.0,
)

@Serializable
data class GalaxyPlanetEvent(
    val id: Long = 0L,
    val eventType: Int = 0,
    val faction: String = "",
    val health: Long = 0L,
    val maxHealth: Long = 0L,
    val startTime: String = "",
    val endTime: String = "",
)

@Serializable
data class GalaxyStatistics(
    val playerCount: Long = 0L,
)

@Serializable
data class GalaxyRegion(
    val name: String = "",
    val description: String = "",
    val health: Long = 0L,
    val maxHealth: Long = 0L,
    val size: Int = 0,
    val regenPerSecond: Double = 0.0,
    val activePlayers: Long = 0L,
)

@Serializable
data class GalaxyPlanet(
    val index: Int = -1,
    val name: String = "",
    val sector: String = "",
    val biome: GalaxyBiome? = null,
    val hazards: List<GalaxyHazard> = emptyList(),
    val position: GalaxyPosition = GalaxyPosition(),
    val waypoints: List<Int> = emptyList(),
    val maxHealth: Long = 0L,
    val health: Long = 0L,
    val disabled: Boolean = false,
    val initialOwner: String = "",
    val currentOwner: String = "",
    val regenPerSecond: Double = 0.0,
    val event: GalaxyPlanetEvent? = null,
    val statistics: GalaxyStatistics = GalaxyStatistics(),
    val attacking: List<Int> = emptyList(),
    val regions: List<GalaxyRegion> = emptyList(),
)

@Serializable
data class GalaxyReward(
    val type: Int = 0,
    val amount: Long = 0L,
)

/**
 * One Major Order objective. [values] and [valueTypes] are parallel arrays:
 * valueType 3 is the target amount and valueType 12 is the target planet
 * index (community-decoded semantics; unknown types stay unlabelled rather
 * than guessed). Task types seen in the wild: 2 extract, 3 eradicate,
 * 7 complete missions, 9 complete operations, 11 liberate, 13 hold.
 */
@Serializable
data class GalaxyTask(
    val type: Int = 0,
    val values: List<Long> = emptyList(),
    val valueTypes: List<Int> = emptyList(),
)

@Serializable
data class GalaxyAssignment(
    val id: Long = 0L,
    val progress: List<Long> = emptyList(),
    val title: String = "",
    val briefing: String = "",
    val description: String = "",
    val tasks: List<GalaxyTask> = emptyList(),
    val reward: GalaxyReward? = null,
    val expiration: String = "",
    val flags: Long = 0L,
)

/** Faction filter chips on the map screen. */
enum class GalaxyFilter(val label: String) {
    ALL("All"),
    ACTIVE("Active"),
    TERMINIDS("Terminids"),
    AUTOMATONS("Automatons"),
    ILLUMINATE("Illuminate"),
    HUMANS("Humans");

    fun matches(planet: GalaxyPlanet): Boolean = when (this) {
        ALL -> true
        ACTIVE -> GalaxyLogic.isActive(planet)
        TERMINIDS -> GalaxyLogic.factionKey(planet.currentOwner) == "terminids"
        AUTOMATONS -> GalaxyLogic.factionKey(planet.currentOwner) == "automatons"
        ILLUMINATE -> GalaxyLogic.factionKey(planet.currentOwner) == "illuminate"
        HUMANS -> GalaxyLogic.factionKey(planet.currentOwner) == "humans"
    }
}

/** Pure, unit-testable logic over the API models. No Android dependencies. */
object GalaxyLogic {

    /** Normalises owner strings ("Automaton" vs "Automatons", case, blanks). */
    fun factionKey(owner: String): String = when (owner.trim().lowercase()) {
        "humans", "human", "super earth" -> "humans"
        "terminids", "terminid" -> "terminids"
        "automaton", "automatons" -> "automatons"
        "illuminate", "illuminates" -> "illuminate"
        else -> "unknown"
    }

    fun factionDisplayName(owner: String): String = when (factionKey(owner)) {
        "humans" -> "Humans (Super Earth)"
        "terminids" -> "Terminids"
        "automatons" -> "Automatons"
        "illuminate" -> "Illuminate"
        else -> if (owner.isBlank()) "unknown" else owner
    }

    /** ARGB colour per faction; the UI wraps this in a Compose Color. */
    fun factionColorArgb(owner: String): Long = when (factionKey(owner)) {
        "humans" -> 0xFFFFD700L // MilitaryYellow
        "terminids" -> 0xFFFF7A00L // orange
        "automatons" -> 0xFFF44336L // FailureRed
        "illuminate" -> 0xFFB388FFL // violet
        else -> 0xFF9E9E9EL // grey = unknown owner
    }

    fun isActive(planet: GalaxyPlanet): Boolean =
        planet.statistics.playerCount > 0L || planet.event != null

    /**
     * Liberation/defence progress in percent, or null when the numbers needed
     * are missing (shown as "unknown", never invented).
     *
     * - Defence event running: event health / event maxHealth.
     * - Human-held, no event: 100 (liberated).
     * - Enemy-held, no event: (1 - health / maxHealth).
     */
    fun liberationPercent(planet: GalaxyPlanet): Double? {
        val event = planet.event
        if (event != null) {
            if (event.maxHealth <= 0L) return null
            return clampPercent(event.health.toDouble() / event.maxHealth.toDouble() * 100.0)
        }
        if (factionKey(planet.currentOwner) == "humans") return 100.0
        if (planet.maxHealth <= 0L) return null
        return clampPercent((1.0 - planet.health.toDouble() / planet.maxHealth.toDouble()) * 100.0)
    }

    /** What [liberationPercent] means for this planet, for explicit labelling. */
    fun progressLabel(planet: GalaxyPlanet): String = when {
        planet.event != null -> "DEFENCE"
        factionKey(planet.currentOwner) == "humans" -> "LIBERATED"
        else -> "LIBERATION"
    }

    private fun clampPercent(value: Double): Double = value.coerceIn(0.0, 100.0)

    /** Most players first; ties broken by running event, then name. */
    fun sortedByActivity(planets: List<GalaxyPlanet>): List<GalaxyPlanet> =
        planets.sortedWith(
            compareByDescending<GalaxyPlanet> { it.statistics.playerCount }
                .thenByDescending { it.event != null }
                .thenBy { it.name.lowercase() }
        )

    fun filterPlanets(
        planets: List<GalaxyPlanet>,
        filter: GalaxyFilter,
        query: String,
    ): List<GalaxyPlanet> {
        val needle = query.trim().lowercase()
        return planets.filter { planet ->
            filter.matches(planet) &&
                (needle.isEmpty() || planet.name.lowercase().contains(needle) ||
                    planet.sector.lowercase().contains(needle))
        }
    }

    /** "42.5%" or "unknown" for a missing percentage. */
    fun formatPercent(percent: Double?): String =
        if (percent == null) "unknown" else String.format("%.1f%%", percent)

    /** Thousands separators without depending on the device locale. */
    fun formatCount(value: Long): String {
        val sign = if (value < 0L) "-" else ""
        val digits = max(value, -value).toString()
        val grouped = digits.reversed().chunked(3).joinToString(",").reversed()
        return sign + grouped
    }

    /**
     * Time left until an ISO-8601 timestamp ("2d 04h", "05h 12m", "12m",
     * "EXPIRED"), or "unknown" when the timestamp cannot be parsed.
     */
    fun formatRemaining(isoTimestamp: String, nowMillis: Long): String {
        val target = parseIsoMillis(isoTimestamp) ?: return "unknown"
        val remaining = target - nowMillis
        if (remaining <= 0L) return "EXPIRED"
        return formatDuration(remaining)
    }

    fun formatDuration(millis: Long): String {
        if (millis <= 0L) return "0m"
        val totalMinutes = millis / 60_000L
        val days = totalMinutes / (24L * 60L)
        val hours = (totalMinutes % (24L * 60L)) / 60L
        val minutes = totalMinutes % 60L
        return when {
            days > 0L -> "${days}d ${pad2(hours)}h"
            hours > 0L -> "${pad2(hours)}h ${pad2(minutes)}m"
            else -> "${minutes}m"
        }
    }

    fun parseIsoMillis(isoTimestamp: String): Long? {
        val text = isoTimestamp.trim()
        if (text.isEmpty()) return null
        try {
            return Instant.parse(text).toEpochMilli()
        } catch (ignored: Exception) {
            // fall through to offset format
        }
        return try {
            OffsetDateTime.parse(text).toInstant().toEpochMilli()
        } catch (ignored: Exception) {
            null
        }
    }

    private fun pad2(value: Long): String = if (value < 10L) "0$value" else value.toString()
}
