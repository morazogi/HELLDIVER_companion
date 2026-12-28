package com.example.helldivers2wrist_pad.advisor

import kotlinx.serialization.Serializable

/** What job a stratagem does in a loadout. Judgement calls, not game data. */
enum class Role(val displayName: String, val gapHint: String) {
    ANTI_TANK("Anti-Tank", "nothing reliably kills chargers/titans/hulks"),
    ANTI_HEAVY("Anti-Heavy", "armored mediums (devastators, hive guards) will be slow"),
    CROWD_CLEAR("Crowd Clear", "chaff swarms will overrun you"),
    AREA_DENIAL("Area Denial", "no way to hold a breach or choke point"),
    SUPPORT("Support", "no resupply/ammo sustain"),
    DEFENSE("Defense", "weak when holding an objective"),
    MOBILITY("Mobility", "no escape/rotation tool"),
    UTILITY("Utility", "no stun/smoke/objective tool"),
}

@Serializable
data class RoleTag(val role: Role, val strength: Int) // 3 primary, 2 secondary, 1 incidental

@Serializable
data class StratagemRoles(
    val id: String,
    val name: String,
    val roles: List<RoleTag>,
    val source: String,
)
