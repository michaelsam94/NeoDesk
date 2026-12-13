package com.neodesk.core.ml

import android.content.Context
import android.os.Build
import com.google.android.play.core.assetpacks.AssetPackManagerFactory
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.ProgressListener
import com.google.mediapipe.tasks.text.textembedder.TextEmbedder
import com.neodesk.core.domain.di.MlDispatcher
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.OnDeviceLlm
import com.neodesk.core.domain.model.FinishReason
import com.neodesk.core.domain.model.StreamEvent
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MediaPipeEmbedder @Inject constructor(
    @ApplicationContext private val context: Context,
    @MlDispatcher private val ml: CoroutineDispatcher,
) : EmbeddingEngine {
    override val modelId: String = "use-lite"
    override val dimension: Int = 512
    private var embedder: TextEmbedder? = null

    override suspend fun isReady(): Boolean = Build.VERSION.SDK_INT >= 28 && modelFile() != null

    override suspend fun embed(texts: List<String>): Outcome<List<FloatArray>> = withContext(ml) {
        if (Build.VERSION.SDK_INT < 28) {
            return@withContext Outcome.Failure(AppError.ModelUnavailable("On-device embeddings need Android 9 or newer"))
        }
        val engine = embedder ?: open() ?: return@withContext Outcome.Failure(AppError.ModelUnavailable("Embedding model is not installed"))
        val vectors = texts.chunked(16).flatMap { batch ->
            batch.map { text ->
                val result = engine.embed(text)
                val floats = result.embeddingResult().embeddings().first().floatEmbedding()
                dimension.let { }
                floats
            }
        }
        Outcome.Success(vectors)
    }

    private fun open(): TextEmbedder? {
        val file = modelFile() ?: return null
        val gpu = runCatching {
            TextEmbedder.createFromOptions(
                context,
                TextEmbedder.TextEmbedderOptions.builder()
                    .setBaseOptions(BaseOptions.builder().setModelAssetPath(file.absolutePath).setDelegate(Delegate.GPU).build())
                    .setL2Normalize(true)
                    .setQuantize(false)
                    .build(),
            )
        }
        embedder = gpu.getOrNull() ?: TextEmbedder.createFromOptions(
            context,
            TextEmbedder.TextEmbedderOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath(file.absolutePath).setDelegate(Delegate.CPU).build())
                .setL2Normalize(true)
                .setQuantize(false)
                .build(),
        )
        return embedder
    }

    fun modelFile(): File? {
        val pack = runCatching {
            AssetPackManagerFactory.getInstance(context).getPackLocation("embedding_model_pack")?.assetsPath()
        }.getOrNull()
        val candidates = listOfNotNull(
            pack?.let { File(it, "models/embedder.tflite") },
            File(context.filesDir, "models/embedder.tflite"),
        )
        return candidates.firstOrNull { it.exists() && it.length() > 1024 }
    }
}

@Singleton
class MediaPipeOnDeviceLlm @Inject constructor(
    @ApplicationContext private val context: Context,
    @MlDispatcher private val ml: CoroutineDispatcher,
) : OnDeviceLlm {
    private var engine: LlmInference? = null
    private var lastUsed = 0L

    override suspend fun isReady(): Boolean = modelFile()?.exists() == true

    override fun generate(prompt: String): Flow<StreamEvent> = callbackFlow {
        val file = modelFile()
        if (file == null) {
            trySend(StreamEvent.Error(AppError.ModelUnavailable("Offline model is not downloaded")))
            close()
            return@callbackFlow
        }
        val llm = withContext(ml) {
            engine ?: LlmInference.createFromOptions(
                context,
                LlmInference.LlmInferenceOptions.builder()
                    .setModelPath(file.absolutePath)
                    .setMaxTokens(1024)
                    .build(),
            ).also { engine = it }
        }
        lastUsed = System.currentTimeMillis()
        val listener = ProgressListener<String> { partial, done ->
            if (!partial.isNullOrEmpty()) trySend(StreamEvent.Token(partial))
            if (done) {
                trySend(StreamEvent.Done(FinishReason.STOP))
                close()
            }
        }
        llm.generateResponseAsync(prompt, listener)
        awaitClose { }
    }.flowOn(ml)

    override suspend fun release() {
        withContext(ml) {
            engine?.close()
            engine = null
        }
    }

    fun onTrimMemory() {
        if (System.currentTimeMillis() - lastUsed > 120_000) {
            engine?.close()
            engine = null
        }
    }

    private fun modelFile(): File? {
        val dir = File(context.noBackupFilesDir, "models")
        return dir.listFiles()?.firstOrNull { it.extension == "bin" || it.extension == "task" || it.name.endsWith(".tflite") }
    }
}
