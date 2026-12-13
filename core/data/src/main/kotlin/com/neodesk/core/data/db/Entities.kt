package com.neodesk.core.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "conversations")
data class ConversationEntity(
    @PrimaryKey val id: String,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pinned: Boolean,
)

@Entity(
    tableName = "messages",
    indices = [Index("conversationId"), Index("status")],
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val conversationId: String,
    val role: String,
    val contentMasked: String,
    val contentLocal: String,
    val status: String,
    val modelId: String?,
    val mode: String?,
    val createdAt: Long,
    val tokenCount: Int,
    val routeReason: String?,
)

@Entity(
    tableName = "message_citations",
    primaryKeys = ["messageId", "chunkId"],
)
data class CitationEntity(
    val messageId: String,
    val chunkId: String,
    val documentId: String,
    val documentTitle: String,
    val page: Int,
    val rank: Int,
    val score: Double,
    val snippet: String,
)

@Fts4(contentEntity = MessageEntity::class)
@Entity(tableName = "messages_fts")
data class MessageFts(
    val contentLocal: String,
    val contentMasked: String,
)

@Entity(tableName = "collections")
data class CollectionEntity(
    @PrimaryKey val id: String,
    val name: String,
)

@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey val id: String,
    val title: String,
    val mimeType: String,
    val sha256: String,
    val pageCount: Int,
    val collectionId: String,
    val status: String,
    val embeddingModelId: String?,
    val sensitivity: String,
    val createdAt: Long,
    val localPath: String,
)

@Entity(
    tableName = "chunks",
    indices = [Index("documentId")],
)
data class ChunkEntity(
    @PrimaryKey val id: String,
    val documentId: String,
    val ordinal: Int,
    val page: Int,
    val text: String,
    val tokenCount: Int,
)

@Entity(tableName = "chunk_embeddings")
data class EmbeddingEntity(
    @PrimaryKey val chunkId: String,
    val dim: Int,
    val vector: ByteArray,
    val quantized: ByteArray?,
)

@Fts4(contentEntity = ChunkEntity::class)
@Entity(tableName = "chunks_fts")
data class ChunkFts(
    val text: String,
)

@Entity(tableName = "tool_calls")
data class ToolCallEntity(
    @PrimaryKey val id: String,
    val messageId: String,
    val toolName: String,
    val argsJson: String,
    val risk: String,
    val status: String,
    val resultJson: String?,
    val confirmedAt: Long?,
    val executedAt: Long?,
    val idempotencyKey: String,
    val summary: String,
)

@Entity(tableName = "outbox")
data class OutboxEntity(
    @PrimaryKey val id: String,
    val toolCallId: String,
    val attempts: Int,
    val nextAttemptAt: Long,
)

@Entity(tableName = "audit_log")
data class AuditEntity(
    @PrimaryKey val id: String,
    val ts: Long,
    val type: String,
    val actor: String,
    val summary: String,
    val payloadJson: String,
    val prevHash: String,
    val hash: String,
    val uploaded: Boolean,
)

@Entity(tableName = "ingestion_jobs")
data class IngestionJobEntity(
    @PrimaryKey val batchId: String,
    val documentIds: String,
    val lastDocumentId: String?,
    val lastChunkOrdinal: Int,
    val chunksDone: Int,
    val chunksTotal: Int,
    val docIndex: Int,
    val docCount: Int,
    val currentTitle: String?,
    val status: String,
)

@Entity(tableName = "model_downloads")
data class ModelDownloadEntity(
    @PrimaryKey val modelId: String,
    val url: String,
    val sha256: String,
    val sizeBytes: Long,
    val minRamMb: Int,
    val downloadedBytes: Long,
    val ready: Boolean,
)

data class ChunkWithDoc(
    @ColumnInfo(name = "id") val id: String,
    val documentId: String,
    val ordinal: Int,
    val page: Int,
    val text: String,
    val tokenCount: Int,
    val title: String,
    val sensitivity: String,
    val score: Double,
)
