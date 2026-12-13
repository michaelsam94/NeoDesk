package com.neodesk.core.domain.model

enum class MessageRole { USER, ASSISTANT, SYSTEM, TOOL }

enum class MessageStatus { COMPLETE, STREAMING, STOPPED, INTERRUPTED, FAILED }

enum class AnswerMode { CLOUD, ON_DEVICE, EXTRACTIVE }

enum class Sensitivity { STANDARD, CONFIDENTIAL_LOCAL_ONLY }

enum class DocumentStatus {
    QUEUED,
    EXTRACTING,
    CHUNKING,
    EMBEDDING,
    READY,
    NEEDS_REINDEX,
    PAUSED,
    FAILED,
    CANCELLED,
}

enum class ToolRisk { LOW, SENSITIVE, CRITICAL }

enum class ToolCallStatus {
    PROPOSED,
    AWAITING_CONFIRMATION,
    RUNNING,
    SUCCEEDED,
    FAILED,
    REJECTED,
    QUEUED,
}

enum class PolicyDecision { AUTO_RUN, REQUIRE_CONFIRM, REQUIRE_CONFIRM_AND_BIOMETRIC, DENY }

enum class PiiKind(val token: String) {
    EMAIL("EMAIL"),
    PHONE("PHONE"),
    CARD("CARD"),
    IBAN("IBAN"),
    NATID("NATID"),
    SECRET("SECRET"),
    HOST("HOST"),
    ADDRESS("ADDRESS"),
    URL("URL"),
}

enum class AuditType {
    TOOL_APPROVED,
    TOOL_REJECTED,
    TOOL_EXECUTED,
    MASKING,
    ROUTE,
    SIGN_IN,
    SIGN_OUT,
    BACKGROUND_STOPPED,
    DATA_WIPE,
    FEEDBACK,
    INGESTION,
}

enum class Transport { SSE, WEBSOCKET }

enum class ThemePreference { SYSTEM, LIGHT, DARK }

enum class FinishReason { STOP, LENGTH, TOOL_CALL, ERROR, CANCELLED }
