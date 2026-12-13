package com.neodesk.feature.knowledge.data

import android.content.Context
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.neodesk.core.data.repo.RoomDocumentRepository
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.IngestionCause
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.ChunkStore
import com.neodesk.core.domain.gateway.DocumentRepository
import com.neodesk.core.domain.gateway.DocumentTextExtractor
import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.IdGenerator
import com.neodesk.core.domain.gateway.UserCancellationFlag
import com.neodesk.core.domain.gateway.VectorIndex
import com.neodesk.core.domain.model.DocumentStatus
import com.neodesk.core.domain.model.ExtractedDocument
import com.neodesk.core.domain.model.ExtractedPage
import com.neodesk.core.domain.model.IngestionProgress
import com.neodesk.core.notifications.ForegroundInfoFactory
import com.neodesk.core.notifications.ForegroundServiceNotificationBuilder
import com.neodesk.core.notifications.NotificationChannels
import com.neodesk.core.notifications.NotificationIds
import com.neodesk.core.security.TinkCrypto
import com.neodesk.feature.knowledge.domain.ChunkDocumentUseCase
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import androidx.hilt.work.HiltWorker
import java.io.File
import java.util.zip.ZipInputStream
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class LocalTextExtractor @Inject constructor(
    @dagger.hilt.android.qualifiers.ApplicationContext private val context: Context,
) : DocumentTextExtractor {
    override suspend fun extract(file: File, mimeType: String): Outcome<ExtractedDocument> = runCatching {
        val pages = when {
            mimeType.contains("pdf") -> pdfPages(file)
            mimeType.contains("wordprocessingml") || file.extension.equals("docx", true) -> listOf(ExtractedPage(1, docxText(file)))
            else -> listOf(ExtractedPage(1, file.readText()))
        }
        Outcome.Success(ExtractedDocument(file.nameWithoutExtension, pages.ifEmpty { listOf(ExtractedPage(1, "")) }))
    }.getOrElse { Outcome.Failure(AppError.IngestionFailed(file.name, IngestionCause.PARSE)) }

    private fun pdfPages(file: File): List<ExtractedPage> {
        PDFBoxResourceLoader.init(context)
        val text = PDDocument.load(file).use { doc ->
            PDFTextStripper().getText(doc)
        }
        if (text.isNotBlank()) return listOf(ExtractedPage(1, text))
        return renderFallback(file)
    }

    private fun renderFallback(file: File): List<ExtractedPage> {
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        PdfRenderer(pfd).use { renderer ->
            return (0 until renderer.pageCount).map { index ->
                ExtractedPage(index + 1, "Scanned page ${index + 1}")
            }
        }
    }

    private fun docxText(file: File): String {
        ZipInputStream(file.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.firstOrNull { it.name == "word/document.xml" } ?: return ""
            val xml = zip.readBytes().toString(Charsets.UTF_8)
            return Regex("<w:t[^>]*>(.*?)</w:t>").findAll(xml).joinToString("") { it.groupValues[1] }
        }
    }
}

@HiltWorker
class DocumentIngestionWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val documents: DocumentRepository,
    private val roomDocs: RoomDocumentRepository,
    private val extractor: LocalTextExtractor,
    private val chunks: ChunkStore,
    private val embedder: EmbeddingEngine,
    private val index: VectorIndex,
    private val ids: IdGenerator,
    private val notif: ForegroundServiceNotificationBuilder,
    private val fgs: ForegroundInfoFactory,
    private val flags: UserCancellationFlag,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val batchId = inputData.getString("batchId") ?: return Result.failure()
        val docIds = inputData.getString("documentIds").orEmpty().split(',').filter { it.isNotBlank() }
            .ifEmpty { roomDocs.documentIdsForBatch(batchId) }
        setForeground(foreground(batchId, 0, 0, null, 0, docIds.size))
        val chunker = ChunkDocumentUseCase()
        var done = 0
        docIds.forEachIndexed { docIndex, docId ->
            if (isStopped) return pauseOrCancel(batchId, docId)
            val document = documents.document(docId) ?: return@forEachIndexed
            documents.updateStatus(docId, DocumentStatus.EXTRACTING, null)
            val extracted = extractor.extract(File(document.localPath), document.mimeType)
            if (extracted is Outcome.Failure) {
                documents.updateStatus(docId, DocumentStatus.FAILED, null)
                return@forEachIndexed
            }
            val pages = (extracted as Outcome.Success).value
            documents.updateStatus(docId, DocumentStatus.CHUNKING, null)
            val piece = chunker.chunk(docId, pages) { ids.newId() }
            chunks.insertChunks(piece)
            documents.updateStatus(docId, DocumentStatus.EMBEDDING, embedder.modelId)
            if (embedder.isReady()) {
                when (val vectors = embedder.embed(piece.map { it.text })) {
                    is Outcome.Success -> vectors.value.forEachIndexed { i, vector ->
                        chunks.saveEmbedding(piece[i].id, vector.size, vector, null)
                        index.upsert(piece[i].id, vector)
                    }
                    is Outcome.Failure -> Unit
                }
            }
            documents.updateStatus(docId, DocumentStatus.READY, embedder.modelId)
            done += piece.size
            val progress = IngestionProgress(batchId, done, done, document.title, docIndex + 1, docIds.size)
            roomDocs.saveProgress(progress, docIds.joinToString(","), docId, piece.size, "RUNNING")
            setForeground(foreground(batchId, done, done.coerceAtLeast(1), document.title, docIndex + 1, docIds.size))
        }
        return Result.success()
    }

    private suspend fun pauseOrCancel(batchId: String, docId: String): Result {
        return if (flags.consume(id.toString())) {
            documents.updateStatus(docId, DocumentStatus.CANCELLED, null)
            Result.failure()
        } else {
            documents.updateStatus(docId, DocumentStatus.PAUSED, null)
            Result.retry()
        }
    }

    private fun foreground(batchId: String, done: Int, total: Int, title: String?, docIndex: Int, docCount: Int) =
        fgs.create(
            NotificationIds.INGESTION,
            notif.build(
                title = applicationContext.getString(com.neodesk.core.notifications.R.string.fgs_ingest_title, title ?: "documents"),
                body = applicationContext.getString(com.neodesk.core.notifications.R.string.fgs_ingest_body, done, total, docIndex, docCount),
                stopLabel = applicationContext.getString(com.neodesk.core.notifications.R.string.fgs_ingest_stop),
                deepLinkUri = Uri.parse("neodesk://app/knowledge/ingestion/$batchId"),
                workId = id,
                channelId = NotificationChannels.INGESTION,
                progress = done,
                max = total.takeIf { it > 0 },
            ),
        )
}

fun ingestionData(batchId: String, documentIds: List<String>) = workDataOf(
    "batchId" to batchId,
    "documentIds" to documentIds.joinToString(","),
)
