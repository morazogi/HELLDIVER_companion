package com.example.helldivers2wrist_pad.advisor

import kotlin.math.ceil

/**
 * Improved damage calculator over the existing [DamageProfile] / [EnemyPart]
 * model: damage to the part, damage routed to main HP via percent-to-main,
 * hits to break, hits to kill (fatal break or main HP, with overflow when
 * known), inner vs outer explosion zones with ExDR, pellet multipliers, DPS /
 * TTK when a fire rate is known, and head-to-head comparison of two
 * stratagems against one part. Unknown inputs stay null with an explanation;
 * durable damage is never guessed (see [Breakpoints.componentDamage]).
 * Pure logic - unit tested.
 *
 * Coordinator wiring note: the extended data schema (main HP, overflow,
 * pellets, explosion inner/outer, fire rate) is not read directly here.
 * Map those fields into [PartExtras] / [ProfileExtras] at the call site once
 * the schema lands; until then callers pass the defaults and the affected
 * outputs come back null with notes.
 */

/** Enemy-part fields beyond the current [EnemyPart] schema. */
data class PartExtras(
    val mainHp: Int? = null,
    /** Percent of overkill damage past the part's HP that reaches main. */
    val overflowPercent: Int? = null,
)

/** Stratagem fields beyond the current [DamageComponent] schema. */
data class ProfileExtras(
    /** Projectiles per shot; assumes every pellet hits. */
    val pellets: Int? = null,
    val explosionInnerDamage: Double? = null,
    val explosionOuterDamage: Double? = null,
    val fireRateRpm: Double? = null,
)

enum class ExplosionZone { INNER, OUTER }

data class DamageReport(
    val damagePerHitToPart: Double?,
    val damagePerHitToMain: Double?,
    val hitsToBreak: Int?,
    /** Hits to drain main HP through percent-to-main (+ overflow), if known. */
    val hitsToKillViaMain: Int?,
    /** Best known kill path: fatal break or main HP, whichever lands first. */
    val hitsToKill: Int?,
    val killPath: String?,
    val dpsToPart: Double?,
    /** Seconds from first hit to the killing hit; needs a fire rate. */
    val ttkSeconds: Double?,
    val notes: List<String>,
)

data class DamageComparison(
    val a: DamageReport,
    val b: DamageReport,
    /** Winning stratagem id, or null on a tie / unknown data. */
    val winnerId: String?,
    val marginHits: Int?,
    val verdict: String,
)

object DamageCalc {

    private const val MAX_SIMULATED_HITS = 100_000

    fun evaluate(
        profile: DamageProfile,
        part: EnemyPart,
        partExtras: PartExtras = PartExtras(),
        profileExtras: ProfileExtras = ProfileExtras(),
        zone: ExplosionZone = ExplosionZone.INNER,
    ): DamageReport {
        val notes = mutableListOf<String>()
        if (profile.components.isEmpty()) {
            return DamageReport(
                null, null, null, null, null, null, null, null,
                listOf("no structured damage data (${profile.parseStatus})"),
            )
        }

        var total = 0.0
        var unknown = false
        var notedPellets = false
        var notedZone = false
        for (component in profile.components) {
            var adjusted = component
            if (component.kind == "explosion" &&
                (profileExtras.explosionInnerDamage != null ||
                    profileExtras.explosionOuterDamage != null)
            ) {
                val zoneDamage = when (zone) {
                    ExplosionZone.INNER -> profileExtras.explosionInnerDamage
                    ExplosionZone.OUTER -> profileExtras.explosionOuterDamage
                }
                if (zoneDamage == null) {
                    unknown = true
                    notes += "${zone.name.lowercase()} explosion damage unknown"
                    continue
                }
                // A single zone value is treated as both standard and durable,
                // which is how explosion components are normally recorded.
                adjusted = component.copy(
                    standardDamage = zoneDamage,
                    durableDamage = zoneDamage,
                )
                if (!notedZone) {
                    notes += "explosion evaluated in the ${zone.name.lowercase()} zone, ExDR applied"
                    notedZone = true
                }
            }
            val damage = Breakpoints.componentDamage(adjusted, part)
            if (damage == null) {
                unknown = true
            } else {
                var dealt = damage
                val pellets = profileExtras.pellets
                if (pellets != null && component.kind == "projectile") {
                    dealt *= pellets.coerceAtLeast(1)
                    if (!notedPellets) {
                        notes += "pellets x${pellets.coerceAtLeast(1)}: assumes every pellet hits"
                        notedPellets = true
                    }
                }
                total += dealt
            }
        }

        if (unknown) {
            notes += "part of this profile cannot be computed honestly " +
                "(unknown AP or durable damage); known components alone deal " +
                "${"%.0f".format(total)}"
            return DamageReport(null, null, null, null, null, null, null, null, notes)
        }

        val damageToPart = total
        if (damageToPart <= 0.0) {
            notes += "cannot penetrate AV${part.armorValue}"
            return DamageReport(0.0, 0.0, null, null, null, null, 0.0, null, notes)
        }

        val damageToMain = part.percentToMain?.let { damageToPart * it / 100.0 }
        if (part.percentToMain == null && !part.fatal) {
            notes += "percent-to-main unknown: damage to main cannot be computed"
        }

        val hitsToBreak = part.hp?.let { ceil(it / damageToPart).toInt() }
        if (part.hp == null) notes += "part HP unknown: hits to break cannot be computed"

        val hitsViaMain = hitsToKillViaMain(
            damageToPart, damageToMain, part, partExtras, notes,
        )

        val fatalHits = if (part.fatal) hitsToBreak else null
        val (hitsToKill, killPath) = when {
            fatalHits != null && (hitsViaMain == null || fatalHits <= hitsViaMain) ->
                fatalHits to "fatal part break"
            hitsViaMain != null -> hitsViaMain to "main HP via percent-to-main"
            else -> null to null
        }
        if (hitsToKill == null && !part.fatal && partExtras.mainHp == null) {
            notes += "main HP unknown: hits to kill cannot be computed"
        }

        val rpm = profileExtras.fireRateRpm
        val dps: Double?
        val ttk: Double?
        if (rpm != null && rpm > 0.0) {
            dps = damageToPart * rpm / 60.0
            ttk = hitsToKill?.let { (it - 1) * 60.0 / rpm }
            if (ttk != null) notes += "TTK counts from the first hit landing"
        } else {
            dps = null
            ttk = null
            notes += "DPS/TTK unknown: fire rate not provided"
        }

        return DamageReport(
            damagePerHitToPart = damageToPart,
            damagePerHitToMain = damageToMain,
            hitsToBreak = hitsToBreak,
            hitsToKillViaMain = hitsViaMain,
            hitsToKill = hitsToKill,
            killPath = killPath,
            dpsToPart = dps,
            ttkSeconds = ttk,
            notes = notes,
        )
    }

    /**
     * Simulate hits until main HP is drained. Each hit routes percent-to-main;
     * the breaking hit also routes [PartExtras.overflowPercent] of its
     * overkill when that is known. Returns null when the inputs needed for an
     * honest answer are missing.
     */
    private fun hitsToKillViaMain(
        damageToPart: Double,
        damageToMain: Double?,
        part: EnemyPart,
        partExtras: PartExtras,
        notes: MutableList<String>,
    ): Int? {
        val mainHp = partExtras.mainHp ?: return null
        if (damageToMain == null) return null
        val overflow = partExtras.overflowPercent
        if (overflow != null && part.hp == null) {
            notes += "overflow given but part HP unknown: overflow not applied"
        }
        if (damageToMain <= 0.0 && (overflow == null || overflow <= 0 || part.hp == null)) {
            notes += "no damage reaches main HP through this part"
            return null
        }
        var mainDealt = 0.0
        var partDealt = 0.0
        var broken = false
        var hits = 0
        while (hits < MAX_SIMULATED_HITS) {
            hits++
            mainDealt += damageToMain
            if (!broken && part.hp != null) {
                partDealt += damageToPart
                if (partDealt >= part.hp) {
                    broken = true
                    if (overflow != null && overflow > 0) {
                        mainDealt += (partDealt - part.hp) * overflow / 100.0
                    }
                }
            }
            if (mainDealt >= mainHp) return hits
            if (broken && damageToMain <= 0.0) break
        }
        notes += "main HP not drained within $MAX_SIMULATED_HITS hits"
        return null
    }

    /** Head-to-head: which stratagem kills/breaks this part in fewer hits. */
    fun compare(
        a: DamageProfile,
        b: DamageProfile,
        part: EnemyPart,
        partExtras: PartExtras = PartExtras(),
        aExtras: ProfileExtras = ProfileExtras(),
        bExtras: ProfileExtras = ProfileExtras(),
        zone: ExplosionZone = ExplosionZone.INNER,
    ): DamageComparison {
        val reportA = evaluate(a, part, partExtras, aExtras, zone)
        val reportB = evaluate(b, part, partExtras, bExtras, zone)
        val hitsA = reportA.hitsToKill ?: reportA.hitsToBreak
        val hitsB = reportB.hitsToKill ?: reportB.hitsToBreak
        val target = "${part.enemy} ${part.part}"
        return when {
            hitsA == null || hitsB == null -> DamageComparison(
                reportA, reportB, null, null,
                "Cannot compare against $target: " +
                    listOfNotNull(
                        if (hitsA == null) "${a.name} unknown" else null,
                        if (hitsB == null) "${b.name} unknown" else null,
                    ).joinToString(", ") + ".",
            )
            hitsA == hitsB -> DamageComparison(
                reportA, reportB, null, 0,
                "Tie against $target: both need $hitsA hits.",
            )
            hitsA < hitsB -> DamageComparison(
                reportA, reportB, a.id, hitsB - hitsA,
                "${a.name} wins against $target: $hitsA hits vs ${b.name} $hitsB " +
                    "(by ${hitsB - hitsA}).",
            )
            else -> DamageComparison(
                reportA, reportB, b.id, hitsA - hitsB,
                "${b.name} wins against $target: $hitsB hits vs ${a.name} $hitsA " +
                    "(by ${hitsA - hitsB}).",
            )
        }
    }
}
