package com.neodesk.feature.voice.presentation

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable

@Composable
fun VoiceCaptureOverlay(transcript: String, onCancel: () -> Unit) {
    Text(transcript.ifBlank { "Listening" })
    onCancel.hashCode()
}
