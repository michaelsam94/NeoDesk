package com.neodesk.core.ml

import com.neodesk.core.domain.di.MlDispatcher
import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.EmbeddingEngine
import com.neodesk.core.domain.gateway.OnDeviceLlm
import com.neodesk.core.domain.model.StreamEvent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.sqrt

/**
 * Small on-device embedder. The MediaPipe native runtime is not packaged so the
 * release APK stays small; this hashed vector is enough for local similarity search.
 */
@Singleton
class LocalEmbedder @Inject constructor(
    @MlDispatcher private val ml: CoroutineDispatcher,
) : EmbeddingEngine {
    override val modelId: String = "local-hash-128"
    override val dimension: Int = 128

    override suspend fun isReady(): Boolean = true

    override suspend fun embed(texts: List<String>): Outcome<List<FloatArray>> = withContext(ml) {
        Outcome.Success(texts.map(::embedOne))
    }

    private fun embedOne(text: String): FloatArray {
        val vector = FloatArray(dimension)
        val tokens = text.lowercase().split(TOKEN).filter { it.length > 1 }
        if (tokens.isEmpty()) return vector
        tokens.forEach { token ->
            val hash = token.hashCode()
            val index = (hash and Int.MAX_VALUE) % dimension
            vector[index] += if ((hash ushr 1) and 1 == 0) 1f else -1f
        }
        var norm = 0f
        for (value in vector) norm += value * value
        norm = sqrt(norm)
        if (norm > 0f) {
            for (index in vector.indices) vector[index] /= norm
        }
        return vector
    }

    private companion object {
        val TOKEN = Regex("[^\\p{L}\\p{N}]+")
    }
}

@Singleton
class UnavailableOnDeviceLlm @Inject constructor() : OnDeviceLlm {
    override suspend fun isReady(): Boolean = false

    override fun generate(prompt: String): Flow<StreamEvent> = flow {
        emit(StreamEvent.Error(AppError.ModelUnavailable("The on-device model runtime is not included in this build")))
    }

    override suspend fun release() = Unit
}
