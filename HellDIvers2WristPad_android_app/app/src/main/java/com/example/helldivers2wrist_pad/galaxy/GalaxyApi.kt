package com.example.helldivers2wrist_pad.galaxy

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.isSuccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Fetches the live galactic war state from the community API
 * (https://api.helldivers2.dev, unofficial — see DATA_SOURCES.md).
 *
 * Rate limit is 5 requests / 10 seconds; this class only ever makes the two
 * requests below, serves a disk cache for [CACHE_TTL_MILLIS], and blocks
 * manual refreshes more often than [MIN_MANUAL_INTERVAL_MILLIS].
 *
 * Failures are never swallowed: with a cache the caller gets the cached data
 * flagged [GalaxySnapshot.stale] plus the error message; without a cache a
 * [GalaxyException] with a readable message is thrown.
 */

data class GalaxySnapshot(
    val planets: List<GalaxyPlanet>,
    val assignments: List<GalaxyAssignment>,
    val fetchedAtMillis: Long,
    val stale: Boolean,
    val errorMessage: String? = null,
    /** Locally recorded observations for Major Order pace (see MajorOrderPace). */
    val history: List<GalaxyHistorySample> = emptyList(),
)

class GalaxyException(message: String, cause: Throwable? = null) : Exception(message, cause)

class GalaxyRepository(
    filesDir: File,
    private val client: HttpClient = defaultClient(),
) {
    private val cacheDir = File(filesDir, "galaxy_cache")
    private val planetsFile = File(cacheDir, "planets.json")
    private val assignmentsFile = File(cacheDir, "assignments.json")
    private val fetchedAtFile = File(cacheDir, "fetched_at.txt")
    private val historyFile = File(cacheDir, "history.json")

    @Volatile
    private var lastSuccessfulFetchMillis: Long = 0L

    /**
     * Loads war state. [forceRefresh] is the manual refresh button; it is
     * still rate-limited so mashing it cannot hammer the API.
     */
    suspend fun load(forceRefresh: Boolean, nowMillis: Long = System.currentTimeMillis()): GalaxySnapshot =
        withContext(Dispatchers.IO) {
            val cached = readCache()
            if (cached != null) {
                val age = nowMillis - cached.fetchedAtMillis
                if (!forceRefresh && age in 0 until CACHE_TTL_MILLIS) return@withContext cached
                if (forceRefresh && nowMillis - lastSuccessfulFetchMillis < MIN_MANUAL_INTERVAL_MILLIS &&
                    lastSuccessfulFetchMillis > 0L
                ) {
                    return@withContext cached
                }
            }

            try {
                val planetsText = fetchText(PLANETS_URL)
                val assignmentsText = fetchText(ASSIGNMENTS_URL)
                val planets = json.decodeFromString<List<GalaxyPlanet>>(planetsText)
                val assignments = json.decodeFromString<List<GalaxyAssignment>>(assignmentsText)
                writeCache(planetsText, assignmentsText, nowMillis)
                lastSuccessfulFetchMillis = nowMillis
                val history = recordHistory(planets, assignments, nowMillis)
                GalaxySnapshot(planets, assignments, nowMillis, stale = false, history = history)
            } catch (error: Exception) {
                val message = describe(error)
                if (cached != null) {
                    cached.copy(stale = true, errorMessage = message)
                } else {
                    throw GalaxyException(
                        "Could not load galactic war data and no cache is available. $message",
                        error,
                    )
                }
            }
        }

    fun close() {
        client.close()
    }

    private suspend fun fetchText(url: String): String {
        val response = client.get(url) {
            header("X-Super-Client", "HELLDIVER_companion")
            header("X-Super-Contact", "github/morazogi")
        }
        if (!response.status.isSuccess()) {
            throw GalaxyException("API returned HTTP ${response.status.value} for $url")
        }
        return response.bodyAsText()
    }

    private fun readCache(): GalaxySnapshot? {
        return try {
            if (!planetsFile.isFile || !assignmentsFile.isFile || !fetchedAtFile.isFile) return null
            val fetchedAt = fetchedAtFile.readText().trim().toLongOrNull() ?: return null
            val planets = json.decodeFromString<List<GalaxyPlanet>>(planetsFile.readText())
            val assignments = json.decodeFromString<List<GalaxyAssignment>>(assignmentsFile.readText())
            if (lastSuccessfulFetchMillis == 0L) lastSuccessfulFetchMillis = fetchedAt
            GalaxySnapshot(planets, assignments, fetchedAt, stale = false, history = readHistory())
        } catch (error: Exception) {
            // A corrupt cache is treated as no cache; the next successful
            // fetch overwrites it. The fetch error path reports clearly if
            // the network is also unavailable.
            null
        }
    }

    private fun readHistory(): List<GalaxyHistorySample> = try {
        if (!historyFile.isFile) emptyList()
        else json.decodeFromString<List<GalaxyHistorySample>>(historyFile.readText())
    } catch (error: Exception) {
        // Corrupt history only loses pace measurement; it restarts clean.
        emptyList()
    }

    /**
     * Appends one pace sample per successful fetch (target planets only),
     * pruned to [HISTORY_RETENTION_MILLIS]. Best-effort like the cache: a
     * disk failure loses pace data, never the load itself.
     */
    private fun recordHistory(
        planets: List<GalaxyPlanet>,
        assignments: List<GalaxyAssignment>,
        nowMillis: Long,
    ): List<GalaxyHistorySample> {
        val assignment = assignments.firstOrNull() ?: return readHistory()
        val byIndex = planets.associateBy { it.index }
        val liberation = assignment.tasks
            .mapNotNull { MajorOrderPace.taskPlanetIndex(it) }
            .distinct()
            .mapNotNull { index ->
                byIndex[index]?.let { planet ->
                    GalaxyLogic.liberationPercent(planet)?.let { index.toString() to it }
                }
            }
            .toMap()
        val sample = GalaxyHistorySample(
            tMillis = nowMillis,
            assignmentId = assignment.id,
            progress = assignment.progress,
            liberationByPlanet = liberation,
        )
        val existing = readHistory().filter { nowMillis - it.tMillis <= HISTORY_RETENTION_MILLIS }
        val last = existing.lastOrNull()
        val updated = if (last != null && last.assignmentId == sample.assignmentId &&
            nowMillis - last.tMillis < MIN_SAMPLE_INTERVAL_MILLIS &&
            last.progress == sample.progress
        ) {
            existing
        } else {
            (existing + sample).takeLast(MAX_HISTORY_SAMPLES)
        }
        try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            writeAtomically(historyFile, json.encodeToString(updated))
        } catch (error: Exception) {
            // best-effort, see above
        }
        return updated
    }

    private fun writeCache(planetsText: String, assignmentsText: String, fetchedAtMillis: Long) {
        try {
            if (!cacheDir.exists()) cacheDir.mkdirs()
            writeAtomically(planetsFile, planetsText)
            writeAtomically(assignmentsFile, assignmentsText)
            writeAtomically(fetchedAtFile, fetchedAtMillis.toString())
        } catch (error: Exception) {
            // Caching is best-effort: fresh data was already fetched, so a
            // disk failure must not fail the load. It only loses the stale
            // fallback for next time.
        }
    }

    private fun writeAtomically(target: File, text: String) {
        val temp = File(target.parentFile, target.name + ".tmp")
        temp.writeText(text)
        if (!temp.renameTo(target)) {
            target.writeText(text)
            temp.delete()
        }
    }

    private fun describe(error: Exception): String = when (error) {
        is GalaxyException -> error.message ?: "API error"
        else -> "${error.javaClass.simpleName}: ${error.message ?: "no details"}"
    }

    companion object {
        const val PLANETS_URL = "https://api.helldivers2.dev/api/v1/planets"
        const val ASSIGNMENTS_URL = "https://api.helldivers2.dev/api/v1/assignments"

        /** Auto-refresh / cache freshness window: 5 minutes. */
        const val CACHE_TTL_MILLIS = 5L * 60L * 1000L

        /** Manual refresh spam guard. */
        const val MIN_MANUAL_INTERVAL_MILLIS = 30L * 1000L

        /** Pace history: keep a week, sample at most every few minutes. */
        const val HISTORY_RETENTION_MILLIS = 7L * 24L * 60L * 60L * 1000L
        const val MIN_SAMPLE_INTERVAL_MILLIS = 4L * 60L * 1000L
        const val MAX_HISTORY_SAMPLES = 1000

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            coerceInputValues = true
        }

        private fun defaultClient(): HttpClient = HttpClient(OkHttp) {
            install(HttpTimeout) {
                requestTimeoutMillis = 20_000L
                connectTimeoutMillis = 10_000L
                socketTimeoutMillis = 20_000L
            }
        }
    }
}
