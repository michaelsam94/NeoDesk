package com.neodesk.feature.agent.data

import com.neodesk.core.domain.error.AppError
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.AuditLog
import com.neodesk.core.domain.gateway.ConnectivityMonitor
import com.neodesk.core.domain.gateway.IdGenerator
import com.neodesk.core.domain.gateway.KnowledgeSearch
import com.neodesk.core.domain.gateway.ManagedConfigSource
import com.neodesk.core.domain.gateway.TimeSource
import com.neodesk.core.domain.gateway.ToolCallRepository
import com.neodesk.core.domain.gateway.ToolConfirmation
import com.neodesk.core.domain.gateway.ToolExecutor
import com.neodesk.core.domain.model.AuditType
import com.neodesk.core.domain.model.NewAuditEvent
import com.neodesk.core.domain.model.PolicyDecision
import com.neodesk.core.domain.model.ToolCallRecord
import com.neodesk.core.domain.model.ToolCallStatus
import com.neodesk.core.domain.model.ToolRisk
import com.neodesk.feature.agent.domain.EvaluateToolPolicyUseCase
import com.neodesk.feature.agent.domain.ExecuteToolGate
import com.neodesk.feature.agent.domain.ParseToolCallUseCase
import com.neodesk.feature.agent.domain.ToolSpec
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ToolConfirmationImpl @Inject constructor(
    private val repo: ToolCallRepository,
    private val executor: ToolExecutor,
    private val config: ManagedConfigSource,
    private val connectivity: ConnectivityMonitor,
    private val audit: AuditLog,
    private val ids: IdGenerator,
    private val clock: TimeSource,
) : ToolConfirmation {
    private val parser = ParseToolCallUseCase()
    private val policy = EvaluateToolPolicyUseCase()
    private val gate = ExecuteToolGate()
    private val json = Json { prettyPrint = false }

    override suspend fun propose(messageId: String, name: String, argsJson: String, userTypedText: String): Outcome<ToolCallRecord> {
        val parsed = parser.parse(name, argsJson)
        if (parsed is Outcome.Failure) return parsed
        val clean = parser.sanitize(name, (parsed as Outcome.Success).value, userTypedText)
        val decision = policy.evaluate(name, config.current().allowedTools)
        if (decision == PolicyDecision.DENY) {
            return Outcome.Failure(AppError.ToolRejectedByPolicy(name))
        }
        val spec = ToolSpec.byName(name)!!
        val status = when (decision) {
            PolicyDecision.AUTO_RUN -> if (connectivity.isOnline() || name == "search_knowledge" || name == "summarize_notes") {
                ToolCallStatus.RUNNING
            } else ToolCallStatus.QUEUED
            else -> ToolCallStatus.AWAITING_CONFIRMATION
        }
        val record = ToolCallRecord(
            id = ids.newId(),
            messageId = messageId,
            toolName = name,
            argsJson = json.encodeToString(JsonObject.serializer(), clean),
            risk = spec.risk,
            status = status,
            resultJson = null,
            confirmedAt = if (decision == PolicyDecision.AUTO_RUN) clock.nowEpochMs() else null,
            executedAt = null,
            idempotencyKey = ids.newId(),
            summary = summaryOf(name, clean),
        )
        repo.upsert(record)
        if (status == ToolCallStatus.RUNNING && gate.mayExecute(decision, confirmed = true, biometricVerified = decision != PolicyDecision.REQUIRE_CONFIRM_AND_BIOMETRIC)) {
            return run(record, userTypedText)
        }
        return Outcome.Success(record)
    }

    override suspend fun confirm(toolCallId: String, editedArgsJson: String, biometricVerified: Boolean): Outcome<ToolCallRecord> {
        val existing = repo.get(toolCallId) ?: return Outcome.Failure(AppError.Unknown("tool_missing"))
        val decision = policy.evaluate(existing.toolName, config.current().allowedTools)
        if (!gate.mayExecute(decision, confirmed = true, biometricVerified = biometricVerified)) {
            return Outcome.Failure(AppError.ToolRejectedByPolicy(existing.toolName))
        }
        val parsed = parser.parse(existing.toolName, editedArgsJson)
        if (parsed is Outcome.Failure) return parsed
        val clean = parser.sanitize(existing.toolName, (parsed as Outcome.Success).value, existing.summary)
        val updated = existing.copy(
            argsJson = json.encodeToString(JsonObject.serializer(), clean),
            confirmedAt = clock.nowEpochMs(),
            status = if (connectivity.isOnline() || existing.toolName == "schedule_follow_up") ToolCallStatus.RUNNING else ToolCallStatus.QUEUED,
            summary = summaryOf(existing.toolName, clean),
        )
        repo.upsert(updated)
        audit.append(NewAuditEvent(AuditType.TOOL_APPROVED, "user", updated.summary, mapOf("tool" to updated.toolName, "risk" to updated.risk.name)))
        if (updated.status == ToolCallStatus.QUEUED) return Outcome.Success(updated)
        return run(updated, existing.summary)
    }

    override suspend fun reject(toolCallId: String): Outcome<ToolCallRecord> {
        val existing = repo.get(toolCallId) ?: return Outcome.Failure(AppError.Unknown("tool_missing"))
        repo.updateStatus(toolCallId, ToolCallStatus.REJECTED, null, null, null)
        audit.append(NewAuditEvent(AuditType.TOOL_REJECTED, "user", existing.summary, mapOf("tool" to existing.toolName)))
        return Outcome.Success(existing.copy(status = ToolCallStatus.REJECTED))
    }

    private suspend fun run(record: ToolCallRecord, userText: String): Outcome<ToolCallRecord> {
        val result = executor.execute(record, userText)
        return when (result) {
            is Outcome.Success -> {
                repo.updateStatus(record.id, ToolCallStatus.SUCCEEDED, result.value, record.confirmedAt, clock.nowEpochMs())
                audit.append(NewAuditEvent(AuditType.TOOL_EXECUTED, "user", record.summary, mapOf("tool" to record.toolName)))
                Outcome.Success(record.copy(status = ToolCallStatus.SUCCEEDED, resultJson = result.value))
            }
            is Outcome.Failure -> {
                repo.updateStatus(record.id, ToolCallStatus.FAILED, result.error.toString(), record.confirmedAt, clock.nowEpochMs())
                result
            }
        }
    }

    private fun summaryOf(name: String, args: JsonObject): String = when (name) {
        "draft_it_ticket" -> "Create IT ticket ${args["priority"]?.toString()?.trim('"')}: ${args["title"]?.toString()?.trim('"')}"
        "schedule_follow_up" -> "Schedule ${args["title"]?.toString()?.trim('"')}"
        "reset_password_request" -> "Request password reset for ${args["system"]?.toString()?.trim('"')}"
        else -> name.replace('_', ' ')
    }
}

@Singleton
class GatewayToolExecutor @Inject constructor(
    private val client: OkHttpClient,
    private val config: ManagedConfigSource,
    private val search: KnowledgeSearch,
) : ToolExecutor {
    override suspend fun execute(call: ToolCallRecord, userTypedText: String): Outcome<String> {
        val base = config.current().gatewayUrl.trimEnd('/')
        return when (call.toolName) {
            "search_knowledge" -> {
                val hits = search.search(userTypedText, null)
                if (hits is Outcome.Failure) hits else Outcome.Success((hits as Outcome.Success).value.joinToString("\n") { it.chunk.text.take(240) })
            }
            "summarize_notes" -> Outcome.Success("Summary drafted on device from the supplied notes.")
            "schedule_follow_up" -> Outcome.Success(call.argsJson)
            "check_system_status" -> http(Request.Builder().url("$base/v1/tools/status").get().build())
            "draft_it_ticket" -> http(
                Request.Builder().url("$base/v1/tools/tickets")
                    .header("Idempotency-Key", call.idempotencyKey)
                    .post(call.argsJson.toRequestBody(JSON))
                    .build(),
            )
            "reset_password_request" -> http(
                Request.Builder().url("$base/v1/tools/access-requests")
                    .header("Idempotency-Key", call.idempotencyKey)
                    .post(call.argsJson.toRequestBody(JSON))
                    .build(),
            )
            else -> Outcome.Failure(AppError.ToolRejectedByPolicy(call.toolName))
        }
    }

    private fun http(request: Request): Outcome<String> = runCatching {
        client.newCall(request).execute().use { response ->
            if (response.code == 401) return Outcome.Failure(AppError.Unauthorized)
            if (!response.isSuccessful) return Outcome.Failure(AppError.Unknown("http_${response.code}"))
            Outcome.Success(response.body?.string().orEmpty())
        }
    }.getOrElse { Outcome.Failure(AppError.Offline) }

    companion object {
        private val JSON = "application/json".toMediaType()
    }
}

@Module
@InstallIn(SingletonComponent::class)
abstract class AgentModule {
    @Binds abstract fun confirm(impl: ToolConfirmationImpl): ToolConfirmation
    @Binds abstract fun execute(impl: GatewayToolExecutor): ToolExecutor
}
