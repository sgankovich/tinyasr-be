package by.tinyasr.dictation

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer

class UnsupportedAudioException(message: String) : IOException(message)

class AudioFileProcessor(context: Context) {
    private val appContext = context.applicationContext

    fun process(uri: Uri, outputFile: File): Long {
        val decodedFile = File.createTempFile("audio-decoded-", ".pcm", appContext.cacheDir)
        try {
            val format = decode(uri, decodedFile)
            return PcmFileConverter.convert(
                decodedFile,
                format.sampleRate,
                format.channelCount,
                outputFile
            )
        } finally {
            decodedFile.delete()
        }
    }

    private fun decode(uri: Uri, outputFile: File): PcmFormat {
        val descriptor = appContext.contentResolver.openAssetFileDescriptor(uri, "r")
            ?: throw UnsupportedAudioException("Cannot open audio file")
        val extractor = MediaExtractor()
        try {
            if (descriptor.length >= 0) {
                extractor.setDataSource(
                    descriptor.fileDescriptor,
                    descriptor.startOffset,
                    descriptor.length
                )
            } else {
                extractor.setDataSource(descriptor.fileDescriptor)
            }

            val trackIndex = findAudioTrack(extractor)
            val trackFormat = extractor.getTrackFormat(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME)
                ?: throw UnsupportedAudioException("Missing audio MIME type")
            val format = readPcmFormat(trackFormat)
            extractor.selectTrack(trackIndex)

            return if (mime in RAW_MIME_TYPES) {
                decodeRaw(extractor, outputFile)
                format
            } else {
                decodeCompressed(extractor, trackFormat, mime, format, outputFile)
            }
        } catch (error: UnsupportedAudioException) {
            throw error
        } catch (error: Exception) {
            throw IOException(
                "Unable to decode audio file: ${error.localizedMessage ?: error.javaClass.simpleName}",
                error
            )
        } finally {
            runCatching { extractor.release() }
            runCatching { descriptor.close() }
        }
    }

    private fun findAudioTrack(extractor: MediaExtractor): Int {
        for (index in 0 until extractor.trackCount) {
            val mime = extractor.getTrackFormat(index).getString(MediaFormat.KEY_MIME)
            if (mime?.startsWith("audio/") == true) {
                return index
            }
        }
        throw UnsupportedAudioException("No audio track found")
    }

    private fun readPcmFormat(format: MediaFormat): PcmFormat {
        val sampleRate = format.intOrNull(MediaFormat.KEY_SAMPLE_RATE)
            ?: throw UnsupportedAudioException("Missing audio sample rate")
        val channelCount = format.intOrNull(MediaFormat.KEY_CHANNEL_COUNT)
            ?: throw UnsupportedAudioException("Missing audio channel count")
        val encoding = format.intOrNull(MediaFormat.KEY_PCM_ENCODING)
            ?: AudioFormat.ENCODING_PCM_16BIT
        if (sampleRate <= 0 || channelCount <= 0) {
            throw UnsupportedAudioException("Invalid audio format")
        }
        if (encoding != AudioFormat.ENCODING_PCM_16BIT) {
            throw UnsupportedAudioException("Only PCM16 audio is supported")
        }
        return PcmFormat(sampleRate, channelCount)
    }

    private fun decodeRaw(extractor: MediaExtractor, outputFile: File) {
        FileOutputStream(outputFile).buffered().use { output ->
            val buffer = ByteBuffer.allocate(RAW_BUFFER_BYTES)
            while (true) {
                buffer.clear()
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    break
                }
                if (size > 0) {
                    output.write(buffer.array(), 0, size)
                }
                extractor.advance()
            }
        }
    }

    private fun decodeCompressed(
        extractor: MediaExtractor,
        trackFormat: MediaFormat,
        mime: String,
        initialFormat: PcmFormat,
        outputFile: File
    ): PcmFormat {
        val decoder = MediaCodec.createDecoderByType(mime)
        try {
            trackFormat.setInteger(MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            decoder.configure(trackFormat, null, null, 0)
            decoder.start()

            var format = initialFormat
            var decodedBytes = 0L
            var inputEnded = false
            var outputEnded = false
            var idleRounds = 0
            val bufferInfo = MediaCodec.BufferInfo()

            FileOutputStream(outputFile).buffered().use { output ->
                while (!outputEnded) {
                    if (!inputEnded) {
                        val inputIndex = decoder.dequeueInputBuffer(CODEC_TIMEOUT_US)
                        if (inputIndex >= 0) {
                            val input = decoder.getInputBuffer(inputIndex)
                                ?: throw IOException("Missing decoder input buffer")
                            input.clear()
                            val size = extractor.readSampleData(input, 0)
                            if (size < 0) {
                                decoder.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    0,
                                    0,
                                    MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputEnded = true
                            } else {
                                decoder.queueInputBuffer(
                                    inputIndex,
                                    0,
                                    size,
                                    extractor.sampleTime,
                                    0
                                )
                                extractor.advance()
                            }
                        }
                    }

                    when (val outputIndex = decoder.dequeueOutputBuffer(bufferInfo, CODEC_TIMEOUT_US)) {
                        MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            idleRounds++
                            if (idleRounds > MAX_IDLE_ROUNDS) {
                                throw IOException("Audio decoder timed out")
                            }
                        }
                        MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val changedFormat = readPcmFormat(decoder.outputFormat)
                            if (decodedBytes > 0 && changedFormat != format) {
                                throw IOException("Audio format changed during decoding")
                            }
                            format = changedFormat
                            idleRounds = 0
                        }
                        else -> if (outputIndex >= 0) {
                            idleRounds = 0
                            val outputBuffer = decoder.getOutputBuffer(outputIndex)
                            if (bufferInfo.size > 0 && outputBuffer != null) {
                                outputBuffer.position(bufferInfo.offset)
                                outputBuffer.limit(bufferInfo.offset + bufferInfo.size)
                                val bytes = ByteArray(outputBuffer.remaining())
                                outputBuffer.get(bytes)
                                output.write(bytes)
                                decodedBytes += bytes.size
                            }
                            decoder.releaseOutputBuffer(outputIndex, false)
                            if (bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                outputEnded = true
                            }
                        }
                    }
                }
            }
            return format
        } finally {
            runCatching { decoder.stop() }
            runCatching { decoder.release() }
        }
    }

    private fun MediaFormat.intOrNull(key: String): Int? =
        if (containsKey(key)) getInteger(key) else null

    private data class PcmFormat(val sampleRate: Int, val channelCount: Int)

    companion object {
        private val RAW_MIME_TYPES = setOf("audio/raw", "audio/pcm")
        private const val RAW_BUFFER_BYTES = 64 * 1024
        private const val CODEC_TIMEOUT_US = 10_000L
        private const val MAX_IDLE_ROUNDS = 1_000
    }
}
