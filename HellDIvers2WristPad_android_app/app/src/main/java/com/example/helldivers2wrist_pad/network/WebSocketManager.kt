package com.example.helldivers2wrist_pad.network

import android.util.Log
import com.example.helldivers2wrist_pad.model.Direction
import io.ktor.client.*
import io.ktor.client.engine.okhttp.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.websocket.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.*
import io.ktor.websocket.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlinx.serialization.json.Json
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class WebSocketManager @Inject constructor() {
    private val client = HttpClient(OkHttp) {
        install(WebSockets) {
            contentConverter = KotlinxWebsocketSerializationConverter(Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
            })
        }
        install(HttpTimeout) {
            requestTimeoutMillis = 15000
            connectTimeoutMillis = 10000
        }
    }

    private var session: DefaultClientWebSocketSession? = null
    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState

    private val pendingAcks = ConcurrentHashMap<String, CompletableDeferred<Unit>>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var heartbeatJob: Job? = null

    sealed class ConnectionState {
        object Disconnected : ConnectionState()
        object Connecting : ConnectionState()
        object Connected : ConnectionState()
        data class Failed(val message: String) : ConnectionState()
    }

    fun connect(ip: String, port: Int) {
        if (_connectionState.value == ConnectionState.Connected || _connectionState.value == ConnectionState.Connecting) return
        _connectionState.value = ConnectionState.Connecting
        
        scope.launch {
            try {
                // Increased timeout and explicit host/port handling
                withTimeout(10000) {
                    session = client.webSocketSession(host = ip, port = port, path = "/") {
                        url.protocol = URLProtocol.WS
                    }
                }
                _connectionState.value = ConnectionState.Connected
                startHeartbeat()
                
                Log.d("WebSocketManager", "Connected to $ip:$port")

                try {
                    for (frame in session!!.incoming) {
                        if (frame is Frame.Text) {
                            val text = frame.readText()
                            try {
                                val message = Json.decodeFromString<Message>(text)
                                if (message is Message.Ack) {
                                    pendingAcks[message.id]?.complete(Unit)
                                    pendingAcks.remove(message.id)
                                }
                            } catch (e: Exception) {
                                Log.e("WebSocketManager", "Failed to parse: $text")
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.e("WebSocketManager", "Session loop error: ${e.message}")
                } finally {
                    handleDisconnect()
                }
            } catch (e: Exception) {
                val errorMsg = when(e) {
                    is TimeoutCancellationException -> "PC NOT FOUND (TIMEOUT)"
                    is java.net.ConnectException -> "CONNECTION REFUSED (CHECK PC APP)"
                    else -> e.localizedMessage ?: "UNKNOWN ERROR"
                }
                _connectionState.value = ConnectionState.Failed(errorMsg)
                Log.e("WebSocketManager", "Connection failed to $ip: $errorMsg", e)
            }
        }
    }

    private fun startHeartbeat() {
        heartbeatJob?.cancel()
        heartbeatJob = scope.launch {
            while (isActive && _connectionState.value == ConnectionState.Connected) {
                delay(30000)
                sendMessage(Message.Ping(UUID.randomUUID().toString()))
            }
        }
    }

    private fun handleDisconnect() {
        heartbeatJob?.cancel()
        _connectionState.value = ConnectionState.Disconnected
        session = null
        pendingAcks.values.forEach { it.cancel() }
        pendingAcks.clear()
    }

    fun disconnect() {
        scope.launch {
            session?.close()
            handleDisconnect()
        }
    }

    suspend fun sendMessage(message: Message, retryCount: Int = 3): Boolean {
        val currentSession = session ?: return false
        val messageId = when (message) {
            is Message.Input -> message.id
            is Message.Ack -> message.id
            is Message.ModeEnter -> message.id ?: UUID.randomUUID().toString()
            is Message.ModeExit -> message.id ?: UUID.randomUUID().toString()
            is Message.Ping -> message.id ?: UUID.randomUUID().toString()
        }

        val ackReceived = CompletableDeferred<Unit>()
        pendingAcks[messageId] = ackReceived

        // repeat(4) means 1 initial attempt + 3 retries
        repeat(retryCount + 1) { attempt ->
            try {
                if (_connectionState.value != ConnectionState.Connected) return false
                currentSession.sendSerialized(message)
                withTimeout(500) {
                    ackReceived.await()
                }
                return true
            } catch (e: Exception) {
                Log.w("WebSocketManager", "Retry $attempt for $messageId")
            }
        }
        
        pendingAcks.remove(messageId)
        return false
    }
}
