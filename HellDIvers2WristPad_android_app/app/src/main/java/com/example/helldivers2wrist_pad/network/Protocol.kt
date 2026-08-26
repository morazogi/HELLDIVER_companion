package com.example.helldivers2wrist_pad.network

import com.example.helldivers2wrist_pad.model.Direction
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
sealed class Message {
    @Serializable
    @SerialName("mode_enter")
    data class ModeEnter(val id: String? = null) : Message()

    @Serializable
    @SerialName("mode_exit")
    data class ModeExit(val id: String? = null) : Message()

    @Serializable
    @SerialName("input")
    data class Input(
        val id: String,
        val direction: Direction
    ) : Message()

    @Serializable
    @SerialName("ping")
    data class Ping(val id: String? = null) : Message()

    @Serializable
    @SerialName("ack")
    data class Ack(val id: String) : Message()
}