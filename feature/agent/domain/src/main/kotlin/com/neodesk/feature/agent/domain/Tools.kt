package com.neodesk.feature.agent.domain

import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.model.PolicyDecision
import com.neodesk.core.domain.model.ToolRisk
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

enum class ArgType { STRING, INT, STRING_LIST }

data class ArgSpec(
    val name: String,
    val type: ArgType,
    val required: Boolean,
    val maxLength: Int = 4_000,
)

sealed class ToolSpec(
    val name: String,
    val risk: ToolRisk,
    val args: List<ArgSpec>,
) {
    data object SearchKnowledge : ToolSpec(
        name = "search_knowledge",
        risk = ToolRisk.LOW,
        args = listOf(
            ArgSpec("query", ArgType.STRING, required = true, maxLength = 500),
            ArgSpec("collectionIds", ArgType.STRING_LIST, required = false),
        ),
    )

    data object CheckSystemStatus : ToolSpec(
        name = "check_system_status",
        risk = ToolRisk.LOW,
        args = listOf(ArgSpec("serviceIds", ArgType.STRING_LIST, required = false)),
    )

    data object SummarizeNotes : ToolSpec(
        name = "summarize_notes",
        risk = ToolRisk.LOW,
        args = listOf(
            ArgSpec("text", ArgType.STRING, required = false, maxLength = 20_000),
            ArgSpec("documentId", ArgType.STRING, required = false, maxLength = 80),
        ),
    )

    data object DraftItTicket : ToolSpec(
        name = "draft_it_ticket",
        risk = ToolRisk.SENSITIVE,
        args = listOf(
            ArgSpec("title", ArgType.STRING, required = true, maxLength = 200),
            ArgSpec("description", ArgType.STRING, required = true, maxLength = 4_000),
            ArgSpec("priority", ArgType.STRING, required = true, maxLength = 8),
            ArgSpec("category", ArgType.STRING, required = true, maxLength = 80),
            ArgSpec("affectedSystems", ArgType.STRING_LIST, required = false),
        ),
    )

    data object ScheduleFollowUp : ToolSpec(
        name = "schedule_follow_up",
        risk = ToolRisk.SENSITIVE,
        args = listOf(
            ArgSpec("title", ArgType.STRING, required = true, maxLength = 200),
            ArgSpec("startIso", ArgType.STRING, required = true, maxLength = 40),
            ArgSpec("durationMin", ArgType.INT, required = true),
            ArgSpec("attendeesEmails", ArgType.STRING_LIST, required = false),
            ArgSpec("notes", ArgType.STRING, required = false, maxLength = 2_000),
        ),
    )

    data object ResetPasswordRequest : ToolSpec(
        name = "reset_password_request",
        risk = ToolRisk.CRITICAL,
        args = listOf(ArgSpec("system", ArgType.STRING, required = true, maxLength = 80)),
    )

    companion object {
        val all: List<ToolSpec> = listOf(
            SearchKnowledge,
            CheckSystemStatus,
            SummarizeNotes,
            DraftItTicket,
            ScheduleFollowUp,
            ResetPasswordRequest,
        )

        fun byName(name: String): ToolSpec? = all.firstOrNull { it.name == name }
    }
}

class ParseToolCallUseCase {
    private val json = Json { ignoreUnknownKeys = false }

    fun parse(name: String, argsJson: String): Outcome<JsonObject> {
        val spec = ToolSpec.byName(name) ?: return Outcome.Failure(AppError.ToolRejectedByPolicy(name))
        val element = try {
            json.parseToJsonElement(argsJson.ifBlank { "{}" })
        } catch (_: Exception) {
            return Outcome.Failure(AppError.Unknown("tool_args_json"))
        }
        val obj = element as? JsonObject ?: return Outcome.Failure(AppError.Unknown("tool_args_type"))
        val known = spec.args.map { it.name }.toSet()
        val extra = obj.keys - known
        if (extra.isNotEmpty()) return Outcome.Failure(AppError.Unknown("tool_args_extra"))
        spec.args.forEach { arg ->
            val value = obj[arg.name]
            if (arg.required && (value == null || value is JsonPrimitive && value.contentOrNull.isNullOrBlank())) {
                return Outcome.Failure(AppError.Unknown("tool_args_missing_${arg.name}"))
            }
            if (value != null && !matches(arg, value)) {
                return Outcome.Failure(AppError.Unknown("tool_args_type_${arg.name}"))
            }
        }
        if (spec == ToolSpec.SummarizeNotes && obj["text"] == null && obj["documentId"] == null) {
            return Outcome.Failure(AppError.Unknown("tool_args_missing_text"))
        }
        return Outcome.Success(obj)
    }

    fun sanitize(name: String, args: JsonObject, userTypedText: String): JsonObject {
        val spec = ToolSpec.byName(name) ?: return args
        val sanitized = mutableMapOf<String, kotlinx.serialization.json.JsonElement>()
        spec.args.forEach { arg ->
            val value = args[arg.name] ?: return@forEach
            sanitized[arg.name] = when (arg.type) {
                ArgType.STRING -> {
                    val raw = (value as? JsonPrimitive)?.contentOrNull.orEmpty().take(arg.maxLength)
                    val cleaned = if (name == ToolSpec.DraftItTicket.name && arg.name == "description") {
                        stripUntrustedUrls(raw, userTypedText)
                    } else {
                        raw
                    }
                    JsonPrimitive(cleaned)
                }
                ArgType.INT -> value
                ArgType.STRING_LIST -> {
                    val array = value as? JsonArray ?: JsonArray(emptyList())
                    JsonArray(array.take(20).map { element ->
                        val text = (element as? JsonPrimitive)?.contentOrNull.orEmpty().take(120)
                        JsonPrimitive(text)
                    })
                }
            }
        }
        return JsonObject(sanitized)
    }

    private fun matches(arg: ArgSpec, value: kotlinx.serialization.json.JsonElement): Boolean = when (arg.type) {
        ArgType.STRING -> value is JsonPrimitive && value.isString
        ArgType.INT -> value is JsonPrimitive && value.contentOrNull?.toIntOrNull() != null
        ArgType.STRING_LIST -> value is JsonArray && value.all { it is JsonPrimitive }
    }

    private fun stripUntrustedUrls(body: String, userTypedText: String): String {
        val url = Regex("https?://\\S+")
        return url.replace(body) { match ->
            if (userTypedText.contains(match.value)) match.value else ""
        }.replace(Regex("[ ]{2,}"), " ").trim()
    }
}

class EvaluateToolPolicyUseCase {
    fun evaluate(toolName: String, allowed: Set<String>): PolicyDecision {
        val spec = ToolSpec.byName(toolName) ?: return PolicyDecision.DENY
        if (allowed.isNotEmpty() && toolName !in allowed) return PolicyDecision.DENY
        return when (spec.risk) {
            ToolRisk.LOW -> PolicyDecision.AUTO_RUN
            ToolRisk.SENSITIVE -> PolicyDecision.REQUIRE_CONFIRM
            ToolRisk.CRITICAL -> PolicyDecision.REQUIRE_CONFIRM_AND_BIOMETRIC
        }
    }
}

class ExecuteToolGate {
    fun mayExecute(decision: PolicyDecision, confirmed: Boolean, biometricVerified: Boolean): Boolean = when (decision) {
        PolicyDecision.DENY -> false
        PolicyDecision.AUTO_RUN -> true
        PolicyDecision.REQUIRE_CONFIRM -> confirmed
        PolicyDecision.REQUIRE_CONFIRM_AND_BIOMETRIC -> confirmed && biometricVerified
    }
}
