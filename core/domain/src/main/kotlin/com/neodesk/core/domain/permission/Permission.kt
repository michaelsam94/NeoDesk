package com.neodesk.core.domain.permission

sealed class AppPermission(val key: String, val fallback: FallbackAction) {
    data object Microphone : AppPermission(
        key = "android.permission.RECORD_AUDIO",
        fallback = FallbackAction("voice_unavailable", showSettingsLink = true),
    )

    data object Notifications : AppPermission(
        key = "android.permission.POST_NOTIFICATIONS",
        fallback = FallbackAction("notifications_off", showSettingsLink = true),
    )
}

data class FallbackAction(val messageKey: String, val showSettingsLink: Boolean)

sealed class PermissionStatus {
    data object Granted : PermissionStatus()

    data object ShowRationale : PermissionStatus()

    data object PermanentlyDenied : PermissionStatus()

    data object NotRequested : PermissionStatus()
}
