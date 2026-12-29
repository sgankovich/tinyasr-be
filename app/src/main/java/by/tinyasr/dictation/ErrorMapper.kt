package by.tinyasr.dictation

import java.io.IOException

enum class ErrorStage {
    PREPARING,
    RECORDING,
    DECODING,
    RECOGNIZING
}

object ErrorMapper {
    fun messageRes(error: Throwable, stage: ErrorStage): Int = when (error) {
        is SecurityException -> R.string.status_permission_denied
        is UnsupportedAudioException -> R.string.status_audio_unsupported
        is IOException, is IllegalStateException -> when (stage) {
            ErrorStage.PREPARING -> R.string.status_error_models
            ErrorStage.RECORDING -> R.string.status_error_recording
            ErrorStage.DECODING -> R.string.status_error_audio_decode
            ErrorStage.RECOGNIZING -> R.string.status_error_recognition
        }
        else -> R.string.status_error_generic
    }
}
