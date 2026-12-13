package com.neodesk.feature.settings.domain

import com.neodesk.core.domain.gateway.ModelRouter
import com.neodesk.core.domain.model.RouteDecision
import com.neodesk.core.domain.model.RouteInput
import com.neodesk.core.domain.model.Sensitivity

class RouteRequestUseCase : ModelRouter {
    override suspend fun route(input: RouteInput): RouteDecision {
        if (input.blocked) {
            return RouteDecision.Extractive("Guardrail blocked cloud generation")
        }
        val localOnly = input.sensitivity == Sensitivity.CONFIDENTIAL_LOCAL_ONLY || input.offlineOnly
        val canOnDevice = input.onDeviceModelReady && input.offlineModelAllowed
        if (localOnly || !input.online || input.preferOnDevice) {
            return if (canOnDevice) {
                RouteDecision.OnDevice(
                    modelId = "gemma-int4",
                    reason = when {
                        localOnly && input.sensitivity == Sensitivity.CONFIDENTIAL_LOCAL_ONLY ->
                            "Document is local-only"
                        input.offlineOnly -> "Offline-only preference"
                        !input.online -> "Device is offline"
                        else -> "On-device preference"
                    },
                )
            } else {
                RouteDecision.Extractive(
                    reason = when {
                        !input.online -> "Offline and no on-device model"
                        localOnly -> "Local-only without an on-device model"
                        else -> "On-device model is not installed"
                    },
                )
            }
        }
        return RouteDecision.Cloud(
            modelId = "gpt-class",
            reason = if (input.masked) "Cloud after on-device masking" else "Cloud gateway",
        )
    }
}
