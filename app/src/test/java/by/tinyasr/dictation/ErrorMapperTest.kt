package by.tinyasr.dictation

import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Test

class ErrorMapperTest {
    @Test
    fun mapsSecurityExceptionToPermissionDenied() {
        ErrorStage.entries.forEach { stage ->
            assertEquals(
                R.string.status_permission_denied,
                ErrorMapper.messageRes(SecurityException("denied"), stage)
            )
        }
    }

    @Test
    fun mapsUnsupportedAudioExceptionToAudioUnsupported() {
        ErrorStage.entries.forEach { stage ->
            assertEquals(
                R.string.status_audio_unsupported,
                ErrorMapper.messageRes(UnsupportedAudioException("bad codec"), stage)
            )
        }
    }

    @Test
    fun mapsIoExceptionsByStage() {
        assertEquals(
            R.string.status_error_models,
            ErrorMapper.messageRes(IOException("missing asset"), ErrorStage.PREPARING)
        )
        assertEquals(
            R.string.status_error_recording,
            ErrorMapper.messageRes(IOException("mic failed"), ErrorStage.RECORDING)
        )
        assertEquals(
            R.string.status_error_audio_decode,
            ErrorMapper.messageRes(IOException("decoder error"), ErrorStage.DECODING)
        )
        assertEquals(
            R.string.status_error_recognition,
            ErrorMapper.messageRes(IOException("jni error"), ErrorStage.RECOGNIZING)
        )
    }

    @Test
    fun mapsIllegalStateExceptionByStage() {
        assertEquals(
            R.string.status_error_recording,
            ErrorMapper.messageRes(IllegalStateException("AudioRecord stop"), ErrorStage.RECORDING)
        )
        assertEquals(
            R.string.status_error_recognition,
            ErrorMapper.messageRes(IllegalStateException("engine state"), ErrorStage.RECOGNIZING)
        )
    }

    @Test
    fun mapsUnexpectedRuntimeExceptionToGenericError() {
        ErrorStage.entries.forEach { stage ->
            assertEquals(
                R.string.status_error_generic,
                ErrorMapper.messageRes(RuntimeException("raw secret detail"), stage)
            )
        }
    }
}
