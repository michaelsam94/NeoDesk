package com.neodesk.core.domain.error

sealed interface AppError {
    data object Offline : AppError

    data object Unauthorized : AppError

    data class RateLimited(val retryAfterSec: Int?) : AppError

    data class GuardrailBlocked(val reasons: List<BlockReason>) : AppError

    data class ToolRejectedByPolicy(val tool: String) : AppError

    data class StreamInterrupted(val partialSaved: Boolean) : AppError

    data class ModelUnavailable(val reason: String) : AppError

    data class IngestionFailed(val docId: String, val cause: IngestionCause) : AppError

    data class Unknown(val code: String) : AppError
}

enum class BlockReason {
    PRIVATE_KEY,
    POLICY,
}

enum class IngestionCause {
    UNSUPPORTED_TYPE,
    PARSE,
    EMBED,
    STORAGE,
    CANCELLED,
}
