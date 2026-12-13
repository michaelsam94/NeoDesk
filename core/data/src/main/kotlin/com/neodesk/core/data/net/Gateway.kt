package com.neodesk.core.data.net

import com.neodesk.core.data.BuildConfig
import com.neodesk.core.domain.di.IoDispatcher
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.LlmGateway
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.model.ChatRequest
import com.neodesk.core.domain.model.FinishReason
import com.neodesk.core.domain.model.ManagedConfig
import com.neodesk.core.domain.model.MessageRole
import com.neodesk.core.domain.model.StreamEvent
import com.neodesk.core.domain.model.Transport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import okhttp3.sse.EventSources
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
private data class WireRequest(
    val conversationId: String,
    val messages: List<WireMessage>,
    val tools: List<String>,
    val context: List<WireContext>,
    val model: String,
    val maskingManifestHash: String,
)

@Serializable
private data class WireMessage(val role: String, val content: String)

@Serializable
private data class WireContext(val chunkId: String, val text: String, val docTitle: String)

@Singleton
class OkHttpLlmGateway @Inject constructor(
    private val client: OkHttpClient,
    private val configSource: ManagedConfigSource,
    @IoDispatcher private val io: CoroutineDispatcher,
) : LlmGateway {
    private val json = Json { ignoreUnknownKeys = true }

    override fun stream(request: ChatRequest): Flow<StreamEvent> = callbackFlow {
        val config = configSource.current()
        if (config.transport == Transport.WEBSOCKET) {
            streamWebSocket(config, request)
            awaitClose { }
            return@callbackFlow
        }
        val body = json.encodeToString(request.toWire()).toRequestBody(JSON)
        val http = Request.Builder()
            .url(config.gatewayUrl.trimEnd('/') + "/v1/chat/stream")
            .header("Accept", "text/event-stream")
            .post(body)
            .build()
        val source = EventSources.createFactory(client).newEventSource(
            http,
            object : EventSourceListener() {
                override fun onEvent(eventSource: EventSource, id: String?, type: String?, data: String) {
                    trySend(parseEvent(type, data))
                }

                override fun onFailure(eventSource: EventSource, t: Throwable?, response: Response?) {
                    val error = when (response?.code) {
                        401 -> AppError.Unauthorized
                        429 -> AppError.RateLimited(response.header("Retry-After")?.toIntOrNull())
                        else -> AppError.StreamInterrupted(partialSaved = true)
                    }
                    trySend(StreamEvent.Error(error))
                    close()
                }

                override fun onClosed(eventSource: EventSource) {
                    close()
                }
            },
        )
        awaitClose { source.cancel() }
    }.buffer(kotlinx.coroutines.channels.Channel.UNLIMITED).flowOn(io)

    private suspend fun kotlinx.coroutines.channels.ProducerScope<StreamEvent>.streamWebSocket(
        config: ManagedConfig,
        request: ChatRequest,
    ) {
        val wsRequest = Request.Builder().url(config.gatewayUrl.trimEnd('/') + "/v1/chat/ws").build()
        val socket = client.newWebSocket(wsRequest, object : okhttp3.WebSocketListener() {
            override fun onMessage(webSocket: okhttp3.WebSocket, text: String) {
                val type = text.substringBefore('\n').removePrefix("event:")
                val data = text.substringAfter("data:", "")
                trySend(parseEvent(type.trim(), data.trim()))
            }

            override fun onFailure(webSocket: okhttp3.WebSocket, t: Throwable, response: Response?) {
                trySend(StreamEvent.Error(AppError.StreamInterrupted(true)))
                close()
            }
        })
        socket.send(json.encodeToString(request.toWire()))
        invokeOnClose { socket.cancel() }
    }

    private fun parseEvent(type: String?, data: String): StreamEvent = when (type) {
        "token" -> StreamEvent.Token(json.decodeFromString<TokenPayload>(data).text)
        "tool_call.delta" -> json.decodeFromString<ToolPayload>(data).let {
            StreamEvent.ToolCallDelta(it.id, it.name, it.argsJsonFragment)
        }
        "citation" -> StreamEvent.Citation(json.decodeFromString<CitationPayload>(data).chunkId)
        "usage" -> json.decodeFromString<UsagePayload>(data).let { StreamEvent.Usage(it.promptTokens, it.completionTokens) }
        "done" -> StreamEvent.Done(runCatching { FinishReason.valueOf(json.decodeFromString<DonePayload>(data).finishReason.uppercase()) }.getOrDefault(FinishReason.STOP))
        "error" -> StreamEvent.Error(AppError.Unknown(data.take(80)))
        else -> StreamEvent.Token(data)
    }

    private fun ChatRequest.toWire() = WireRequest(
        conversationId,
        messages.map { WireMessage(it.role.toWire(), it.content) },
        tools,
        context.map { WireContext(it.chunkId, it.text, it.docTitle) },
        model,
        maskingManifestHash,
    )

    private fun MessageRole.toWire() = name.lowercase()

    companion object {
        private val JSON = "application/json".toMediaType()
    }
}

@Serializable private data class TokenPayload(val text: String)
@Serializable private data class ToolPayload(val id: String, val name: String, val argsJsonFragment: String)
@Serializable private data class CitationPayload(val chunkId: String)
@Serializable private data class UsagePayload(val promptTokens: Int = 0, val completionTokens: Int = 0)
@Serializable private data class DonePayload(val finishReason: String = "stop")

@Singleton
class DelegatingGateway @Inject constructor(
    private val remote: OkHttpLlmGateway,
    private val configSource: ManagedConfigSource,
) : LlmGateway {
    override fun stream(request: ChatRequest): Flow<StreamEvent> = callbackFlow {
        val config = configSource.current()
        if (!config.debugPreview) {
            remote.stream(request).collect { send(it) }
            close()
            return@callbackFlow
        }
        val answer = buildString {
            append("NeoDesk preview answer. ")
            if (request.context.isEmpty()) {
                append("Add a document in Knowledge to cite a local passage. ")
            } else {
                append("Using ")
                append(request.context.size)
                append(" on-device passage")
                if (request.context.size != 1) append("s")
                append(". ")
            }
            append("Sensitive values stay masked until they are restored on this device.")
        }
        answer.chunked(24).forEach { piece ->
            send(StreamEvent.Token(piece))
            kotlinx.coroutines.delay(40)
        }
        request.context.take(3).forEach { send(StreamEvent.Citation(it.chunkId)) }
        send(StreamEvent.Done(FinishReason.STOP))
        close()
        awaitClose { }
    }
}

@Singleton
class ManagedRestrictions @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
) : ManagedConfigSource {
    private val state = kotlinx.coroutines.flow.MutableStateFlow(read())

    override fun observe(): Flow<ManagedConfig> = state

    override suspend fun current(): ManagedConfig = read().also { state.value = it }

    private fun read(): ManagedConfig {
        val restrictions = context.getSystemService(android.content.RestrictionsManager::class.java)
            ?.applicationRestrictions
        if (restrictions == null || restrictions.isEmpty) {
            return if (BuildConfig.DEBUG) debugPreview() else emptyConfig()
        }
        return ManagedConfig(
            configured = restrictions.getString("gateway_url").orEmpty().isNotBlank(),
            gatewayUrl = restrictions.getString("gateway_url").orEmpty(),
            tenantId = restrictions.getString("tenant_id").orEmpty(),
            allowedTools = restrictions.getString("allowed_tools").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            piiPolicyLevel = restrictions.getString("pii_policy_level") ?: "standard",
            offlineModelAllowed = restrictions.getBoolean("offline_model_allowed", true),
            transport = if (restrictions.getString("transport") == "websocket") Transport.WEBSOCKET else Transport.SSE,
            blockScreenshots = restrictions.getBoolean("block_screenshots", false),
            oidcIssuer = restrictions.getString("oidc_issuer").orEmpty(),
            oidcClientId = restrictions.getString("oidc_client_id").orEmpty(),
            companyName = restrictions.getString("company_name") ?: "your company",
            internalDomains = restrictions.getString("internal_domains").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            certPins = restrictions.getString("cert_pins").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() },
            nationalIdFormats = restrictions.getString("national_id_formats").orEmpty().split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet(),
            maskInternalHosts = restrictions.getBoolean("mask_internal_hosts", true),
            allowUnmask = restrictions.getBoolean("allow_unmask", true),
            debugPreview = false,
        )
    }

    private fun debugPreview() = ManagedConfig(
        configured = true,
        gatewayUrl = "https://127.0.0.1:8443",
        tenantId = "debug",
        allowedTools = emptySet(),
        piiPolicyLevel = "standard",
        offlineModelAllowed = true,
        transport = Transport.SSE,
        blockScreenshots = false,
        oidcIssuer = "",
        oidcClientId = "",
        companyName = "Debug preview",
        internalDomains = listOf("corp.example"),
        certPins = emptyList(),
        nationalIdFormats = setOf("EGYPT", "KSA", "UAE", "ES_DNI"),
        maskInternalHosts = true,
        allowUnmask = true,
        debugPreview = true,
    )

    private fun emptyConfig() = debugPreview().copy(
        configured = false,
        gatewayUrl = "",
        companyName = "this device",
    )
}

@Singleton
class NetworkConnectivity @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: android.content.Context,
    @IoDispatcher private val io: CoroutineDispatcher,
) : ConnectivityMonitor {
    override fun observe(): Flow<Boolean> = callbackFlow {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        val callback = object : android.net.ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: android.net.Network) { trySend(true) }
            override fun onLost(network: android.net.Network) { trySend(manager.activeNetwork != null) }
        }
        manager.registerDefaultNetworkCallback(callback)
        trySend(manager.activeNetwork != null)
        awaitClose { manager.unregisterNetworkCallback(callback) }
    }.flowOn(io)

    override suspend fun isOnline(): Boolean {
        val manager = context.getSystemService(android.net.ConnectivityManager::class.java)
        return manager.activeNetwork != null
    }
}
