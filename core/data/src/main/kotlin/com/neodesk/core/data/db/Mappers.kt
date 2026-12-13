package com.neodesk.core.data.db

import com.neodesk.core.domain.model.AnswerMode
import com.neodesk.core.domain.model.AuditRecord
import com.neodesk.core.domain.model.AuditType
import com.neodesk.core.domain.model.ChunkRecord
import com.neodesk.core.domain.model.Citation
import com.neodesk.core.domain.model.Collection
import com.neodesk.core.domain.model.Conversation
import com.neodesk.core.domain.model.DocumentRecord
import com.neodesk.core.domain.model.DocumentStatus
import com.neodesk.core.domain.model.Message
import com.neodesk.core.domain.model.MessageRole
import com.neodesk.core.domain.model.MessageStatus
import com.neodesk.core.domain.model.RetrievedChunk
import com.neodesk.core.domain.model.Sensitivity
import com.neodesk.core.domain.model.ToolCallRecord
import com.neodesk.core.domain.model.ToolCallStatus
import com.neodesk.core.domain.model.ToolRisk
import java.nio.ByteBuffer
import java.nio.ByteOrder

fun ConversationEntity.toDomain() = Conversation(id, title, createdAt, updatedAt, pinned)

fun MessageEntity.toDomain(citations: List<CitationEntity>) = Message(
    id = id,
    conversationId = conversationId,
    role = MessageRole.valueOf(role),
    contentMasked = contentMasked,
    contentLocal = contentLocal,
    status = MessageStatus.valueOf(status),
    modelId = modelId,
    mode = mode?.let(AnswerMode::valueOf),
    createdAt = createdAt,
    tokenCount = tokenCount,
    citations = citations.map { it.toDomain() },
    routeReason = routeReason,
)

fun CitationEntity.toDomain() = Citation(chunkId, documentId, documentTitle, page, rank, score, snippet)

fun Citation.toEntity(messageId: String) = CitationEntity(
    messageId, chunkId, documentId, documentTitle, page, rank, score, snippet,
)

fun DocumentEntity.toDomain() = DocumentRecord(
    id, title, mimeType, sha256, pageCount, collectionId,
    DocumentStatus.valueOf(status), embeddingModelId, Sensitivity.valueOf(sensitivity), createdAt, localPath,
)

fun ChunkWithDoc.toRetrieved() = RetrievedChunk(
    chunk = ChunkRecord(id, documentId, ordinal, page, text, tokenCount),
    documentTitle = title,
    score = score,
    sensitivity = Sensitivity.valueOf(sensitivity),
)

fun ToolCallEntity.toDomain() = ToolCallRecord(
    id, messageId, toolName, argsJson, ToolRisk.valueOf(risk), ToolCallStatus.valueOf(status),
    resultJson, confirmedAt, executedAt, idempotencyKey, summary,
)

fun AuditEntity.toDomain() = AuditRecord(
    id, ts, AuditType.valueOf(type), actor, summary, payloadJson, prevHash, hash, uploaded,
)

fun FloatArray.toBlob(): ByteArray {
    val buffer = ByteBuffer.allocate(size * 4).order(ByteOrder.LITTLE_ENDIAN)
    forEach { buffer.putFloat(it) }
    return buffer.array()
}

fun ByteArray.toFloats(): FloatArray {
    val buffer = ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN)
    return FloatArray(size / 4) { buffer.float }
}
