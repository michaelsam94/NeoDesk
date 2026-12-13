package com.neodesk.feature.voice.domain

import com.neodesk.core.domain.gateway.SpeechToText
import com.neodesk.core.domain.gateway.TextToSpeechGateway
import kotlinx.coroutines.flow.Flow

class StartDictationUseCase(private val speech: SpeechToText) {
    fun start(onPartial: (String) -> Unit): Flow<String> = speech.recognize(onPartial)

    fun stop() = speech.stop()

    fun onDevice(): Boolean = speech.onDeviceAvailable()
}

class ReadAloudUseCase(private val tts: TextToSpeechGateway) {
    suspend fun speak(contentLocal: String) {
        val spoken = MASKED.replace(contentLocal) { match ->
            val kind = match.groupValues[1].lowercase()
            "redacted $kind"
        }
        tts.speak(spoken)
    }

    fun stop() = tts.stop()

    companion object {
        private val MASKED = Regex("‹([A-Z]+)_\\d+›")
    }
}

class TranscriptToIntentUseCase {
    fun normalize(transcript: String): String = transcript.trim()
}
