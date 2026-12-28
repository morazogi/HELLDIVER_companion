package com.example.helldivers2wrist_pad.advisor

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.math.ceil

/**
 * Structured damage model. Values are parsed from the repo's existing free-text strings
 * (marked unverified) or retrieved from helldivers.wiki.gg on
 * 2026-12-28 (confidence wiki_retrieved_2026-12-28) - see DATA_SOURCES.md.
 * Unknown durable damage stays null; it is never guessed.
 */
@Serializable
data class DamageComponent(
    val kind: String, // projectile | explosion | melee | dot
    val label: String? = null,
    @SerialName("standard_damage") val standardDamage: Double,
    @SerialName("durable_damage") val durableDamage: Double? = null,
    @SerialName("armor_penetration") val armorPenetration: Int? = null,
    val per: String, // per_round, per_bomb, per_second, per_hit, ...
    val confidence: String,
    // Optional wiki-retrieved fields (2026-12-28 schema extension).
    // apByAngle: AP at direct / slight / large / extreme impact angle.
    @SerialName("ap_by_angle") val apByAngle: List<Int?>? = null,
    val element: String? = null,
    val demo: Int? = null, // demolition force
    val stun: Int? = null, // stagger/stun force
    val push: Int? = null, // push force
    val pellets: Int? = null,
    @SerialName("explosion_inner_radius_m") val explosionInnerRadiusM: Double? = null,
    @SerialName("explosion_outer_radius_m") val explosionOuterRadiusM: Double? = null,
    @SerialName("explosion_max_radius_m") val explosionMaxRadiusM: Double? = null, // shockwave radius
    @SerialName("status_effects") val statusEffects: List<String> = emptyList(),
    @SerialName("fire_rate_rpm") val fireRateRpm: Int? = null,
    val source: String? = null,
    @SerialName("retrieved_at") val retrievedAt: String? = null,
)

@Serializable
data class DamageProfile(
    val id: String,
    val name: String,
    @SerialName("raw_damage") val rawDamage: String? = null,
    @SerialName("raw_armor_penetration") val rawArmorPenetration: String? = null,
    val components: List<DamageComponent> = emptyList(),
    @SerialName("parse_status") val parseStatus: String,
    val source: String? = null,
    @SerialName("retrieved_at") val retrievedAt: String? = null,
    @SerialName("game_version") val gameVersion: String? = null,
)

@Serializable
data class EnemyPart(
    val enemy: String,
    val faction: String,
    val part: String,
    val hp: Int? = null,
    @SerialName("armor_value") val armorValue: Int,
    @SerialName("durable_percent") val durablePercent: Int,
    @SerialName("percent_to_main") val percentToMain: Int? = null,
    val fatal: Boolean,
    @SerialName("explosion_damage_resistance_percent")
    val explosionDamageResistancePercent: Int? = null,
    val confidence: String,
    val source: String,
    @SerialName("main_hp") val mainHp: Int? = null,
    @SerialName("overflow_percent") val overflowPercent: Int? = null,
    val constitution: Int? = null,
    @SerialName("retrieved_at") val retrievedAt: String? = null,
    @SerialName("game_version") val gameVersion: String? = null,
)

object Breakpoints {

    /** AP > AV: 100%, AP == AV: 65%, AP < AV: 0. */
    fun armorMultiplier(ap: Int, av: Int): Double = when {
        ap > av -> 1.0
        ap == av -> 0.65
        else -> 0.0
    }

    /**
     * Damage one component deals to one enemy part, or null when it cannot be
     * computed honestly (unknown AP, or unknown durable damage against a
     * part that is partly durable).
     */
    fun componentDamage(component: DamageComponent, part: EnemyPart): Double? {
        val ap = component.armorPenetration ?: return null
        val mult = armorMultiplier(ap, part.armorValue)
        if (mult == 0.0) return 0.0
        val durableShare = part.durablePercent / 100.0
        val blended = when {
            durableShare == 0.0 -> component.standardDamage
            component.durableDamage != null ->
                component.standardDamage * (1 - durableShare) +
                    component.durableDamage * durableShare
            else -> return null // would require guessing durable damage
        }
        var result = blended * mult
        if (component.kind == "explosion") {
            val exdr = part.explosionDamageResistancePercent
            if (exdr != null) result *= (1 - exdr / 100.0)
        }
        return result
    }

    data class Estimate(
        val damagePerHit: Double?, // null = unknown, see note
        val hitsToBreak: Int?,     // null = unknown or cannot damage
        val note: String,
    )

    /**
     * Rough hits-to-break for a whole stratagem profile against a part.
     * Sums components of one hit/round; ignores percent-to-main, overflow,
     * explosion radius falloff and angle effects.
     */
    fun estimate(profile: DamageProfile, part: EnemyPart): Estimate {
        if (profile.components.isEmpty()) {
            return Estimate(null, null, "no structured damage data (${profile.parseStatus})")
        }
        var total = 0.0
        var unknown = false
        for (c in profile.components) {
            val d = componentDamage(c, part)
            if (d == null) unknown = true else total += d
        }
        if (unknown) {
            return Estimate(
                null, null,
                "durable damage unknown for part of this profile; " +
                    "known components alone deal ${"%.0f".format(total)}",
            )
        }
        if (total <= 0.0) return Estimate(0.0, null, "cannot penetrate AV${part.armorValue}")
        val hp = part.hp ?: return Estimate(total, null, "part HP unknown")
        return Estimate(total, ceil(hp / total).toInt(), "rough: ignores %-to-main and falloff")
    }
}
