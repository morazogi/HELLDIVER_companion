package com.example.helldivers2wrist_pad.model

import kotlinx.serialization.Serializable

@Serializable
data class Stratagem(
    val id: String? = null,
    val name: String,
    val category: String? = null,
    val sequence: List<Direction>,
    @kotlinx.serialization.SerialName("icon_path")
    val iconPath: String? = null,
    val cooldown: String? = null,
    val damage: String? = null,
    @kotlinx.serialization.SerialName("armor_penetration")
    val armorPenetration: String? = null,
    @kotlinx.serialization.SerialName("call_in_time")
    val callInTime: String? = null,
    val uses: String? = null
)
