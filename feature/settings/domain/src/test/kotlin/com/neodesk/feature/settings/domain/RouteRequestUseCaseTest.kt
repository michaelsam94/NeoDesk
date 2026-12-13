package com.neodesk.feature.settings.domain

import com.neodesk.core.domain.model.AnswerMode
import com.neodesk.core.domain.model.RouteInput
import com.neodesk.core.domain.model.Sensitivity
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class RouteRequestUseCaseTest {
    private val router = RouteRequestUseCase()

    @Test
    fun matrix() = runTest {
        assertEquals(AnswerMode.CLOUD, router.route(input(online = true)).mode)
        assertEquals(
            AnswerMode.EXTRACTIVE,
            router.route(input(online = false, model = false)).mode,
        )
        assertEquals(
            AnswerMode.ON_DEVICE,
            router.route(input(online = false, model = true)).mode,
        )
        assertEquals(
            AnswerMode.ON_DEVICE,
            router.route(input(online = true, sensitivity = Sensitivity.CONFIDENTIAL_LOCAL_ONLY, model = true)).mode,
        )
        assertEquals(
            AnswerMode.EXTRACTIVE,
            router.route(input(online = true, sensitivity = Sensitivity.CONFIDENTIAL_LOCAL_ONLY, model = false)).mode,
        )
        assertEquals(
            AnswerMode.EXTRACTIVE,
            router.route(input(online = true, offlineOnly = true, model = false)).mode,
        )
        assertEquals(
            AnswerMode.ON_DEVICE,
            router.route(input(online = true, preferOnDevice = true, model = true)).mode,
        )
        assertEquals(
            AnswerMode.EXTRACTIVE,
            router.route(input(online = true, model = true, offlineAllowed = false, offline = true)).mode,
        )
        assertEquals(AnswerMode.EXTRACTIVE, router.route(input(online = true, blocked = true)).mode)
    }

    private fun input(
        online: Boolean = true,
        offlineOnly: Boolean = false,
        sensitivity: Sensitivity = Sensitivity.STANDARD,
        model: Boolean = true,
        offlineAllowed: Boolean = true,
        blocked: Boolean = false,
        masked: Boolean = false,
        preferOnDevice: Boolean = false,
        offline: Boolean = false,
    ) = RouteInput(
        online = online,
        offlineOnly = offlineOnly || offline,
        sensitivity = sensitivity,
        onDeviceModelReady = model,
        offlineModelAllowed = offlineAllowed,
        blocked = blocked,
        masked = masked,
        preferOnDevice = preferOnDevice,
    )
}
