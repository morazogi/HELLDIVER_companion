package com.example.helldivers2wrist_pad.galaxy

import kotlinx.serialization.Serializable

/**
 * Major Order pace tracking.
 *
 * The community API gives a snapshot, not a rate. Pace therefore comes from
 * samples this device records on every successful refresh (see
 * [GalaxyRepository]): the observed change in objective progress / planet
 * liberation over the sample window, compared with the rate required to
 * finish before the assignment deadline. Until enough samples exist the
 * verdict is COLLECTING and only the required rate is shown — a rate is
 * never invented from player counts.
 */

/** One recorded observation, persisted locally by [GalaxyRepository]. */
@Serializable
data class GalaxyHistorySample(
    val tMillis: Long = 0L,
    val assignmentId: Long = 0L,
    /** Raw assignment progress, parallel to the assignment's tasks. */
    val progress: List<Long> = emptyList(),
    /** Liberation percent by planet index (as string keys for JSON). */
    val liberationByPlanet: Map<String, Double> = emptyMap(),
)

enum class PaceVerdict(val label: String) {
    COMPLETE("COMPLETE"),
    ON_PACE("ON PACE"),
    BEHIND("BEHIND PACE"),
    COLLECTING("COLLECTING RATE DATA"),
    EXPIRED("EXPIRED"),
    UNKNOWN("PACE UNKNOWN"),
}

/** A decoded Major Order objective, ready to render. */
data class MajorOrderObjective(
    val index: Int,
    val type: Int,
    val label: String,
    val planetIndex: Int?,
    val planetName: String?,
    val progress: Long,
    val goal: Long?,
    /** 0..100, or null when it cannot be computed honestly. */
    val percent: Double?,
    val isLiberation: Boolean,
    val isHold: Boolean,
    val complete: Boolean,
)

data class ObjectivePace(
    val objective: MajorOrderObjective,
    val verdict: PaceVerdict,
    /** Observed rate: percent-points/hour for liberation, units/hour otherwise. */
    val ratePerHour: Double?,
    /** Rate needed from now to finish by the deadline, same units. */
    val requiredPerHour: Double?,
    /** Projected finish time at the observed rate, or null. */
    val etaMillis: Long?,
    /** Span of history the rate was measured over. */
    val sampleSpanMillis: Long?,
    val unitLabel: String,
)

object MajorOrderPace {

    /** Minimum history span before a measured rate is trusted. */
    const val MIN_SAMPLE_SPAN_MILLIS = 20L * 60L * 1000L

    /** Preferred rate window; older baselines are used only if needed. */
    const val RATE_WINDOW_MILLIS = 6L * 60L * 60L * 1000L
    const val MAX_BASELINE_AGE_MILLIS = 24L * 60L * 60L * 1000L

    fun taskTypeLabel(type: Int): String = when (type) {
        2 -> "Extract"
        3 -> "Eradicate"
        7 -> "Complete missions"
        9 -> "Complete operations"
        11 -> "Liberate"
        13 -> "Hold"
        else -> "Objective type $type"
    }

    /** Target amount (valueType 3), or null when the task carries none. */
    fun taskGoal(task: GalaxyTask): Long? =
        task.values.getOrNull(task.valueTypes.indexOf(3))

    /** Target planet index (valueType 12), or null when absent. */
    fun taskPlanetIndex(task: GalaxyTask): Int? =
        task.values.getOrNull(task.valueTypes.indexOf(12))?.toInt()

    fun decodeObjectives(
        assignment: GalaxyAssignment,
        planets: List<GalaxyPlanet>,
    ): List<MajorOrderObjective> {
        val byIndex = planets.associateBy { it.index }
        return assignment.tasks.mapIndexed { index, task ->
            val planetIndex = taskPlanetIndex(task)
            val planet = planetIndex?.let { byIndex[it] }
            val goal = taskGoal(task)
            val progress = assignment.progress.getOrElse(index) { 0L }
            val isLiberation = task.type == 11
            val isHold = task.type == 13
            val percent = when {
                isLiberation || isHold ->
                    planet?.let { GalaxyLogic.liberationPercent(it) }
                goal != null && goal > 0L ->
                    (progress.toDouble() / goal.toDouble() * 100.0).coerceIn(0.0, 100.0)
                else -> null
            }
            val complete = when {
                goal != null && goal > 0L && progress >= goal -> true
                isLiberation && percent != null && percent >= 100.0 -> true
                else -> false
            }
            val label = buildString {
                append(taskTypeLabel(task.type))
                if (planet != null && planet.name.isNotBlank()) {
                    append(' ')
                    append(planet.name)
                } else if (planetIndex != null && (isLiberation || isHold)) {
                    append(" planet #")
                    append(planetIndex)
                }
            }
            MajorOrderObjective(
                index = index,
                type = task.type,
                label = label,
                planetIndex = planetIndex,
                planetName = planet?.name?.ifBlank { null },
                progress = progress,
                goal = goal,
                percent = percent,
                isLiberation = isLiberation,
                isHold = isHold,
                complete = complete,
            )
        }
    }

    fun assess(
        assignment: GalaxyAssignment,
        planets: List<GalaxyPlanet>,
        history: List<GalaxyHistorySample>,
        nowMillis: Long,
    ): List<ObjectivePace> {
        val deadline = GalaxyLogic.parseIsoMillis(assignment.expiration)
        val samples = history
            .filter { it.assignmentId == assignment.id && it.tMillis <= nowMillis }
            .sortedBy { it.tMillis }
        return decodeObjectives(assignment, planets).map { objective ->
            assessObjective(objective, planets, samples, deadline, nowMillis)
        }
    }

    /** Worst verdict wins; an order is only ON PACE when every objective is. */
    fun overallVerdict(paces: List<ObjectivePace>): PaceVerdict = when {
        paces.isEmpty() -> PaceVerdict.UNKNOWN
        paces.all { it.verdict == PaceVerdict.COMPLETE } -> PaceVerdict.COMPLETE
        paces.any { it.verdict == PaceVerdict.BEHIND } -> PaceVerdict.BEHIND
        paces.any { it.verdict == PaceVerdict.EXPIRED } -> PaceVerdict.EXPIRED
        paces.any { it.verdict == PaceVerdict.COLLECTING } -> PaceVerdict.COLLECTING
        paces.any { it.verdict == PaceVerdict.UNKNOWN } -> PaceVerdict.UNKNOWN
        else -> PaceVerdict.ON_PACE
    }

    private fun assessObjective(
        objective: MajorOrderObjective,
        planets: List<GalaxyPlanet>,
        samples: List<GalaxyHistorySample>,
        deadline: Long?,
        nowMillis: Long,
    ): ObjectivePace {
        val unit = if (objective.isLiberation || objective.isHold) "%/h" else "/h"
        fun result(
            verdict: PaceVerdict,
            rate: Double? = null,
            required: Double? = null,
            eta: Long? = null,
            span: Long? = null,
        ) = ObjectivePace(objective, verdict, rate, required, eta, span, unit)

        if (objective.complete) return result(PaceVerdict.COMPLETE)
        if (deadline == null) return result(PaceVerdict.UNKNOWN)
        if (deadline <= nowMillis) return result(PaceVerdict.EXPIRED)

        // Holding a human planet until expiry is on pace by definition;
        // the risk is a defence event, which the map already flags.
        val planet = objective.planetIndex?.let { idx -> planets.firstOrNull { it.index == idx } }
        if (objective.isHold && planet != null &&
            GalaxyLogic.factionKey(planet.currentOwner) == "humans" && planet.event == null
        ) {
            return result(PaceVerdict.ON_PACE)
        }

        val current: Double
        val target: Double
        if (objective.isLiberation || objective.isHold) {
            current = objective.percent ?: return result(PaceVerdict.UNKNOWN)
            target = 100.0
        } else {
            val goal = objective.goal ?: return result(PaceVerdict.UNKNOWN)
            if (goal <= 0L) return result(PaceVerdict.UNKNOWN)
            current = objective.progress.toDouble()
            target = goal.toDouble()
        }

        val hoursLeft = (deadline - nowMillis).toDouble() / 3_600_000.0
        val required = (target - current) / hoursLeft

        val baseline = pickBaseline(samples, nowMillis)
            ?: return result(PaceVerdict.COLLECTING, required = required)
        val baselineValue = baselineValue(objective, baseline)
            ?: return result(PaceVerdict.COLLECTING, required = required)
        val spanMillis = nowMillis - baseline.tMillis
        val rate = (current - baselineValue) / (spanMillis.toDouble() / 3_600_000.0)
        if (rate <= 0.0) {
            return result(PaceVerdict.BEHIND, rate = rate, required = required, span = spanMillis)
        }
        val eta = nowMillis + ((target - current) / rate * 3_600_000.0).toLong()
        return result(
            verdict = if (eta <= deadline) PaceVerdict.ON_PACE else PaceVerdict.BEHIND,
            rate = rate,
            required = required,
            eta = eta,
            span = spanMillis,
        )
    }

    /**
     * Oldest usable baseline: prefer one inside the rate window so the rate
     * reflects current momentum, fall back to anything within a day. Needs
     * at least [MIN_SAMPLE_SPAN_MILLIS] of span.
     */
    private fun pickBaseline(
        samples: List<GalaxyHistorySample>,
        nowMillis: Long,
    ): GalaxyHistorySample? {
        val usable = samples.filter { nowMillis - it.tMillis >= MIN_SAMPLE_SPAN_MILLIS }
        if (usable.isEmpty()) return null
        return usable.firstOrNull { nowMillis - it.tMillis <= RATE_WINDOW_MILLIS }
            ?: usable.lastOrNull { nowMillis - it.tMillis <= MAX_BASELINE_AGE_MILLIS }
    }

    private fun baselineValue(
        objective: MajorOrderObjective,
        sample: GalaxyHistorySample,
    ): Double? = if (objective.isLiberation || objective.isHold) {
        objective.planetIndex?.let { sample.liberationByPlanet[it.toString()] }
    } else {
        sample.progress.getOrNull(objective.index)?.toDouble()
    }

    /** "+1.24%/h", "-0.30%/h", "+12,345/h" (counts rounded). */
    fun formatRate(ratePerHour: Double?, unitLabel: String): String {
        if (ratePerHour == null) return "unknown"
        val sign = if (ratePerHour < 0) "-" else "+"
        val magnitude = kotlin.math.abs(ratePerHour)
        return if (unitLabel == "%/h") {
            String.format("%s%.2f%%/h", sign, magnitude)
        } else {
            sign + GalaxyLogic.formatCount(magnitude.toLong()) + "/h"
        }
    }

    fun formatRequired(requiredPerHour: Double?, unitLabel: String): String {
        if (requiredPerHour == null) return "unknown"
        return if (unitLabel == "%/h") {
            String.format("%.2f%%/h", requiredPerHour)
        } else {
            GalaxyLogic.formatCount(requiredPerHour.toLong()) + "/h"
        }
    }
}
