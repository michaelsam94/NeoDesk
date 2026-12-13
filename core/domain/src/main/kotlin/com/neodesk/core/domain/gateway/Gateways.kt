package com.neodesk.core.domain.gateway

import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.model.AuditRecord
import com.neodesk.core.domain.model.ChatRequest
import com.neodesk.core.domain.model.ChunkRecord
import com.neodesk.core.domain.model.Citation
import com.neodesk.core.domain.model.Collection
import com.neodesk.core.domain.model.Conversation
import com.neodesk.core.domain.model.DocumentRecord
import com.neodesk.core.domain.model.DocumentStatus
import com.neodesk.core.domain.model.DownloadProgress
import com.neodesk.core.domain.model.ExtractedDocument
import com.neodesk.core.domain.model.GuardrailResult
import com.neodesk.core.domain.model.IngestionProgress
import com.neodesk.core.domain.model.LexicalHit
import com.neodesk.core.domain.model.ManagedConfig
import com.neodesk.core.domain.model.MaskingManifest
import com.neodesk.core.domain.model.Message
import com.neodesk.core.domain.model.MessageStatus
import com.neodesk.core.domain.model.NewAuditEvent
import com.neodesk.core.domain.model.OfflineModelManifest
import com.neodesk.core.domain.model.OfflineModelState
import com.neodesk.core.domain.model.PiiPolicy
import com.neodesk.core.domain.model.PiiSpan
import com.neodesk.core.domain.model.RetrievedChunk
import com.neodesk.core.domain.model.RouteDecision
import com.neodesk.core.domain.model.RouteInput
import com.neodesk.core.domain.model.ScoredId
import com.neodesk.core.domain.model.Session
import com.neodesk.core.domain.model.StreamEvent
import com.neodesk.core.domain.model.StreamingPhase
import com.neodesk.core.domain.model.ToolCallRecord
import com.neodesk.core.domain.model.ToolCallStatus
import com.neodesk.core.domain.model.UserPreferences
import com.neodesk.core.domain.permission.AppPermission
import com.neodesk.core.domain.permission.PermissionStatus
import kotlinx.coroutines.flow.Flow
import java.io.File

interface IdGenerator {
    fun newId(): String
}

interface TimeSource {
    fun nowEpochMs(): Long
}

interface ChatRepository {
    fun observeConversations(): Flow<List<Conversation>>

    fun observeMessages(conversationId: String): Flow<List<Message>>

    suspend fun conversation(id: String): Conversation?

    suspend fun createConversation(title: String): Conversation

    suspend fun touch(conversationId: String, title: String?)

    suspend fun insertMessage(message: Message)

    suspend fun appendMaskedAndLocal(messageId: String, maskedDelta: String, localDelta: String)

    suspend fun updateMessage(
        messageId: String,
        status: MessageStatus,
        modelId: String?,
        mode: com.neodesk.core.domain.model.AnswerMode?,
        routeReason: String?,
        tokenCount: Int?,
    )

    suspend fun replaceMessageContent(messageId: String, masked: String, local: String)

    suspend fun saveCitations(messageId: String, citations: List<Citation>)

    suspend fun searchConversations(query: String): List<Conversation>

    suspend fun deleteConversation(id: String)

    suspend fun markInterruptedStreaming()

    suspend fun message(id: String): Message?

    suspend fun listMessages(conversationId: String): List<Message>
}

interface LlmGateway {
    fun stream(request: ChatRequest): Flow<StreamEvent>
}

interface EmbeddingEngine {
    val modelId: String
    val dimension: Int

    suspend fun isReady(): Boolean

    suspend fun embed(texts: List<String>): Outcome<List<FloatArray>>
}

interface VectorIndex {
    suspend fun upsert(id: String, vector: FloatArray)

    suspend fun remove(id: String)

    suspend fun search(query: FloatArray, k: Int): List<ScoredId>

    suspend fun size(): Int

    suspend fun vectorOf(id: String): FloatArray?

    suspend fun clear()
}

interface DocumentTextExtractor {
    suspend fun extract(file: File, mimeType: String): Outcome<ExtractedDocument>
}

interface PiiDetector {
    val name: String

    fun detect(text: String, policy: PiiPolicy): List<PiiSpan>
}

interface PromptGuardrail {
    suspend fun scan(text: String, policy: PiiPolicy): GuardrailResult

    fun unmask(text: String, manifest: MaskingManifest): String

    fun manifestHash(manifest: MaskingManifest): String
}

interface ModelRouter {
    suspend fun route(input: RouteInput): RouteDecision
}

interface OnDeviceLlm {
    suspend fun isReady(): Boolean

    fun generate(prompt: String): Flow<StreamEvent>

    suspend fun release()
}

interface KnowledgeSearch {
    suspend fun search(query: String, collectionIds: Set<String>?): Outcome<List<RetrievedChunk>>
}

interface ChunkStore {
    suspend fun lexicalSearch(query: String, limit: Int, collectionIds: Set<String>?): List<LexicalHit>

    suspend fun chunksByIds(ids: List<String>): List<RetrievedChunk>

    suspend fun insertChunks(chunks: List<ChunkRecord>)

    suspend fun saveEmbedding(chunkId: String, dim: Int, vector: FloatArray, quantized: ByteArray?)

    suspend fun deleteByDocument(documentId: String)

    suspend fun allVectors(): List<Pair<String, FloatArray>>
}

interface DocumentRepository {
    fun observeDocuments(): Flow<List<DocumentRecord>>

    fun observeCollections(): Flow<List<Collection>>

    suspend fun document(id: String): DocumentRecord?

    suspend fun upsert(document: DocumentRecord)

    suspend fun updateStatus(id: String, status: DocumentStatus, embeddingModelId: String?)

    suspend fun delete(id: String)

    suspend fun ensureDefaultCollection(): Collection

    fun observeIngestion(batchId: String): Flow<IngestionProgress?>
}

interface SecureFileStore {
    suspend fun import(source: File, documentId: String): File

    suspend fun read(documentId: String): File

    suspend fun delete(documentId: String)
}

interface ToolCallRepository {
    fun observeForMessage(messageId: String): Flow<List<ToolCallRecord>>

    fun observeOutbox(): Flow<List<ToolCallRecord>>

    suspend fun upsert(call: ToolCallRecord)

    suspend fun get(id: String): ToolCallRecord?

    suspend fun updateStatus(id: String, status: ToolCallStatus, resultJson: String?, confirmedAt: Long?, executedAt: Long?)

    suspend fun confirmedPending(): List<ToolCallRecord>
}

interface ToolExecutor {
    suspend fun execute(call: ToolCallRecord, userTypedText: String): Outcome<String>
}

interface ToolConfirmation {
    suspend fun propose(messageId: String, name: String, argsJson: String, userTypedText: String): Outcome<ToolCallRecord>

    suspend fun confirm(toolCallId: String, editedArgsJson: String, biometricVerified: Boolean): Outcome<ToolCallRecord>

    suspend fun reject(toolCallId: String): Outcome<ToolCallRecord>
}

interface AuditLog {
    suspend fun append(event: NewAuditEvent): AuditRecord

    fun observe(): Flow<List<AuditRecord>>

    suspend fun get(id: String): AuditRecord?

    suspend fun pendingUpload(limit: Int): List<AuditRecord>

    suspend fun markUploaded(ids: List<String>)

    suspend fun verifyChain(): Boolean
}

interface ConnectivityMonitor {
    fun observe(): Flow<Boolean>

    suspend fun isOnline(): Boolean
}

interface SessionRepository {
    fun observe(): Flow<Session?>

    suspend fun current(): Session?

    suspend fun save(session: Session)

    suspend fun clear()

    suspend fun preferences(): UserPreferences

    suspend fun updatePreferences(transform: (UserPreferences) -> UserPreferences)
}

interface ManagedConfigSource {
    fun observe(): Flow<ManagedConfig>

    suspend fun current(): ManagedConfig
}

interface AuthGateway {
    suspend fun authorizationRequest(): Outcome<String>

    suspend fun exchangeCode(callbackUri: String): Outcome<Session>

    suspend fun refresh(session: Session): Outcome<Session>

    suspend fun endSession()
}

interface IntegrityClient {
    suspend fun requestToken(nonce: String): Outcome<String>
}

interface PermissionGateway {
    fun status(permission: AppPermission): PermissionStatus
}

interface SpeechToText {
    fun recognize(partial: (String) -> Unit): Flow<String>

    fun stop()

    fun onDeviceAvailable(): Boolean
}

interface TextToSpeechGateway {
    suspend fun speak(text: String)

    fun stop()
}

interface OfflineModelRepository {
    suspend fun refreshManifest(): Outcome<OfflineModelManifest>

    suspend fun state(): OfflineModelState

    fun progress(): Flow<DownloadProgress?>

    suspend fun checkpoint(downloadedBytes: Long)

    suspend fun file(): File

    suspend fun delete()

    suspend fun verify(): Boolean

    suspend fun deviceRamMb(): Int
}

interface FeedbackReporter {
    suspend fun report(messageId: String, reason: String): Outcome<Unit>
}

interface DirectoryLookup {
    suspend fun search(query: String): Outcome<List<String>>
}

interface DataDeletionGateway {
    suspend fun requestServerDeletion(): Outcome<String>

    suspend fun wipeLocal()
}

interface BackgroundWorkController {
    suspend fun enqueueIngestion(batchId: String)

    suspend fun enqueueModelDownload(modelId: String)

    suspend fun enqueueOutbox()

    fun observeIngestionWork(batchId: String): Flow<Boolean>
}

interface ChatGenerationController {
    suspend fun start(conversationId: String, assistantMessageId: String, request: ChatRequest, manifest: MaskingManifest?)

    fun stop(conversationId: String)

    fun phase(conversationId: String): Flow<StreamingPhase>
}

interface BiometricGate {
    suspend fun canAuthenticate(): Boolean
}

interface UserCancellationFlag {
    fun mark(workId: String)

    fun consume(workId: String): Boolean
}
