package com.neodesk.feature.agent.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.neodesk.core.domain.error.Outcome
import com.neodesk.core.domain.gateway.TimeSource
import com.neodesk.core.domain.gateway.ToolCallRepository
import com.neodesk.core.domain.gateway.ToolExecutor
import com.neodesk.core.domain.model.ToolCallStatus
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject

@HiltWorker
class OutboxSyncWorker @AssistedInject constructor(
    @Assisted context: Context,
    @Assisted params: WorkerParameters,
    private val tools: ToolCallRepository,
    private val executor: ToolExecutor,
    private val clock: TimeSource,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val pending = tools.confirmedPending().filter { it.confirmedAt != null && it.status == ToolCallStatus.QUEUED }
        if (pending.isEmpty()) return Result.success()
        var retry = false
        pending.forEach { call ->
            when (val result = executor.execute(call, call.summary)) {
                is Outcome.Success -> tools.updateStatus(call.id, ToolCallStatus.SUCCEEDED, result.value, call.confirmedAt, clock.nowEpochMs())
                is Outcome.Failure -> {
                    tools.updateStatus(call.id, ToolCallStatus.QUEUED, null, call.confirmedAt, null)
                    retry = true
                }
            }
        }
        return if (retry) Result.retry() else Result.success()
    }
}
