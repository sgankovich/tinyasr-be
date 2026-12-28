package by.tinyasr.dictation

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class PcmRecorder(context: Context, private val outputFile: File) {
    private val context = context.applicationContext

    private val bufferSize = AudioRecord.getMinBufferSize(
        SAMPLE_RATE,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).also { size ->
        if (size <= 0) {
            throw IOException("AudioRecord is unavailable: $size")
        }
    }.let { maxOf(it, MIN_BUFFER_BYTES) }

    private val audioRecord = createAudioRecord()

    @Volatile
    private var acceptingAudio = true

    fun recordBlocking(): Long {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            audioRecord.release()
            throw SecurityException("Microphone permission is not granted")
        }
        if (audioRecord.state != AudioRecord.STATE_INITIALIZED) {
            audioRecord.release()
            throw IOException("AudioRecord initialization failed")
        }

        var samplesWritten = 0L
        try {
            FileOutputStream(outputFile).buffered(1024 * 1024).use { output ->
                audioRecord.startRecording()
                if (audioRecord.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
                    throw IOException("AudioRecord did not start")
                }

                val buffer = ByteArray(bufferSize)
                while (acceptingAudio) {
                    val count = audioRecord.read(buffer, 0, buffer.size)
                    if (!acceptingAudio) {
                        break
                    }
                    when {
                        count > 0 -> {
                            if (count % BYTES_PER_SAMPLE != 0) {
                                throw IOException("AudioRecord returned an incomplete sample")
                            }
                            output.write(buffer, 0, count)
                            samplesWritten += count / BYTES_PER_SAMPLE
                        }
                        count == 0 -> Unit
                        else -> throw IOException("AudioRecord read failed: $count")
                    }
                }
                output.flush()
            }
        } finally {
            stop()
            audioRecord.release()
        }
        return samplesWritten
    }

    @Synchronized
    fun stop() {
        acceptingAudio = false
        try {
            if (audioRecord.state == AudioRecord.STATE_INITIALIZED &&
                audioRecord.recordingState == AudioRecord.RECORDSTATE_RECORDING
            ) {
                audioRecord.stop()
            }
        } catch (_: IllegalStateException) {
        }
    }

    private fun createAudioRecord(): AudioRecord {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            throw SecurityException("Microphone permission is not granted")
        }
        return AudioRecord(
            MediaRecorder.AudioSource.MIC,
            SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferSize
        )
    }

    companion object {
        private const val SAMPLE_RATE = 16_000
        private const val BYTES_PER_SAMPLE = 2
        private const val MIN_BUFFER_BYTES = 3_200
    }
}
