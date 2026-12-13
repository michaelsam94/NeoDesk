package com.neodesk.core.domain.model

data class Conversation(
    val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean,
)

data class Citation(
    val chunkId: String,
    val documentId: String,
    val documentTitle: String,
    val page: Int,
    val rank: Int,
    val score: Double,
    val snippet: String,
)

data class Message(
    val id: String,
    val conversationId: String,
    val role: MessageRole,
    val contentMasked: String,
    val contentLocal: String,
    val status: MessageStatus,
    val modelId: String?,
    val mode: AnswerMode?,
    val createdAt: Long,
    val tokenCount: Int,
    val citations: List<Citation> = emptyList(),
    val routeReason: String? = null,
)

data class Collection(
    val id: String,
    val name: String,
)

data class DocumentRecord(
    val id: String,
    val title: String,
    val mimeType: String,
    val sha256: String,
    val pageCount: Int,
    val collectionId: String,
    val status: DocumentStatus,
    val embeddingModelId: String?,
    val sensitivity: Sensitivity,
    val createdAt: Long,
    val localPath: String,
)

data class ChunkRecord(
    val id: String,
    val documentId: String,
    val ordinal: Int,
    val page: Int,
    val text: String,
    val tokenCount: Int,
)

data class RetrievedChunk(
    val chunk: ChunkRecord,
    val documentTitle: String,
    val score: Double,
    val sensitivity: Sensitivity,
)

data class LexicalHit(
    val chunkId: String,
    val rank: Int,
    val bm25: Double,
)

data class ScoredId(
    val id: String,
    val score: Double,
)

data class ToolCallRecord(
    val id: String,
    val messageId: String,
    val toolName: String,
    val argsJson: String,
    val risk: ToolRisk,
    val status: ToolCallStatus,
    val resultJson: String?,
    val confirmedAt: Long?,
    val executedAt: Long?,
    val idempotencyKey: String,
    val summary: String,
)

data class AuditRecord(
    val id: String,
    val ts: Long,
    val type: AuditType,
    val actor: String,
    val summary: String,
    val payloadJson: String,
    val prevHash: String,
    val hash: String,
    val uploaded: Boolean,
)

data class NewAuditEvent(
    val type: AuditType,
    val actor: String,
    val summary: String,
    val payload: Map<String, String>,
)

data class Session(
    val subject: String,
    val email: String,
    val displayName: String,
    val accessToken: String,
    val refreshToken: String,
    val accessTokenExpiryEpochMs: Long,
)

data class UserPreferences(
    val disclosureAccepted: Boolean,
    val offlineOnly: Boolean,
    val useDynamicColor: Boolean,
    val readAloudEnabled: Boolean,
    val theme: ThemePreference,
    val notificationDenialCount: Int,
    val installationId: String,
    val preferOnDevice: Boolean,
)

data class ManagedConfig(
    val configured: Boolean,
    val gatewayUrl: String,
    val tenantId: String,
    val allowedTools: Set<String>,
    val piiPolicyLevel: String,
    val offlineModelAllowed: Boolean,
    val transport: Transport,
    val blockScreenshots: Boolean,
    val oidcIssuer: String,
    val oidcClientId: String,
    val companyName: String,
    val internalDomains: List<String>,
    val certPins: List<String>,
    val nationalIdFormats: Set<String>,
    val maskInternalHosts: Boolean,
    val allowUnmask: Boolean,
    val debugPreview: Boolean,
)

data class PiiPolicy(
    val level: String,
    val nationalIdFormats: Set<String>,
    val internalDomains: List<String>,
    val maskInternalHosts: Boolean,
    val allowUnmask: Boolean,
)

data class PiiSpan(
    val start: Int,
    val end: Int,
    val kind: PiiKind,
    val original: String,
    val confidence: Double,
) {
    fun overlaps(other: PiiSpan): Boolean = start < other.end && other.start < end
}

data class MaskEntry(
    val token: String,
    val original: String,
    val kind: PiiKind,
)

data class MaskingManifest(
    val entries: List<MaskEntry>,
) {
    fun originals(): List<String> = entries.map { it.original }
}

sealed interface GuardrailResult {
    data object Allow : GuardrailResult

    data class Masked(
        val maskedText: String,
        val manifest: MaskingManifest,
    ) : GuardrailResult

    data class Block(val reasons: List<com.neodesk.core.domain.error.BlockReason>) : GuardrailResult
}

data class RouteInput(
    val online: Boolean,
    val offlineOnly: Boolean,
    val sensitivity: Sensitivity,
    val onDeviceModelReady: Boolean,
    val offlineModelAllowed: Boolean,
    val blocked: Boolean,
    val masked: Boolean,
    val preferOnDevice: Boolean,
)

sealed interface RouteDecision {
    val reason: String
    val mode: AnswerMode

    data class Cloud(val modelId: String, override val reason: String) : RouteDecision {
        override val mode: AnswerMode = AnswerMode.CLOUD
    }

    data class OnDevice(val modelId: String, override val reason: String) : RouteDecision {
        override val mode: AnswerMode = AnswerMode.ON_DEVICE
    }

    data class Extractive(override val reason: String) : RouteDecision {
        override val mode: AnswerMode = AnswerMode.EXTRACTIVE
    }
}

data class ChatTurn(
    val role: MessageRole,
    val content: String,
)

data class ContextSnippet(
    val chunkId: String,
    val text: String,
    val docTitle: String,
)

data class ChatRequest(
    val conversationId: String,
    val messages: List<ChatTurn>,
    val tools: List<String>,
    val context: List<ContextSnippet>,
    val model: String,
    val maskingManifestHash: String,
)

sealed interface StreamEvent {
    data class Token(val text: String) : StreamEvent

    data class ToolCallDelta(
        val id: String,
        val name: String,
        val argsJsonFragment: String,
    ) : StreamEvent

    data class Citation(val chunkId: String) : StreamEvent

    data class Usage(val promptTokens: Int, val completionTokens: Int) : StreamEvent

    data class Done(val finishReason: FinishReason) : StreamEvent

    data class Error(val error: com.neodesk.core.domain.error.AppError) : StreamEvent
}

data class ExtractedPage(val page: Int, val text: String)

data class ExtractedDocument(val title: String, val pages: List<ExtractedPage>)

data class IngestionProgress(
    val batchId: String,
    val chunksDone: Int,
    val chunksTotal: Int,
    val currentDocTitle: String?,
    val docIndex: Int,
    val docCount: Int,
)

data class OfflineModelManifest(
    val id: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val minRamMb: Int,
)

data class OfflineModelState(
    val manifest: OfflineModelManifest?,
    val downloadedBytes: Long,
    val ready: Boolean,
    val path: String?,
)

data class DownloadProgress(
    val downloadedBytes: Long,
    val totalBytes: Long,
    val etaSec: Int?,
)

enum class StreamingPhase { IDLE, AWAITING_FIRST_TOKEN, STREAMING, STOPPING }
