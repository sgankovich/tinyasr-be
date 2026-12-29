package by.tinyasr.dictation

import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.RandomAccessFile
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

object PcmFileConverter {
    fun convert(
        sourceFile: File,
        sourceSampleRate: Int,
        sourceChannelCount: Int,
        targetFile: File,
        targetSampleRate: Int = TARGET_SAMPLE_RATE
    ): Long {
        require(sourceSampleRate > 0) { "Invalid source sample rate" }
        require(sourceChannelCount > 0) { "Invalid source channel count" }
        require(targetSampleRate > 0) { "Invalid target sample rate" }

        val frameSize = sourceChannelCount * BYTES_PER_SAMPLE
        val sourceLength = sourceFile.length()
        if (sourceLength == 0L) {
            FileOutputStream(targetFile).close()
            return 0L
        }
        if (sourceLength % frameSize != 0L) {
            throw IOException("Incomplete PCM frame")
        }

        val sourceFrames = sourceLength / frameSize
        val targetFrames = ceil(
            sourceFrames.toDouble() * targetSampleRate / sourceSampleRate
        ).toLong()

        RandomAccessFile(sourceFile, "r").use { input ->
            BufferedOutputStream(FileOutputStream(targetFile)).use { output ->
                var outputStart = 0L
                while (outputStart < targetFrames) {
                    val outputEnd = minOf(outputStart + OUTPUT_BLOCK_FRAMES, targetFrames)
                    val firstPosition = outputStart.toDouble() * sourceSampleRate / targetSampleRate
                    val lastPosition = (outputEnd - 1).toDouble() * sourceSampleRate / targetSampleRate
                    val firstFrame = floor(firstPosition).toLong().coerceIn(0L, sourceFrames - 1)
                    val lastFrame = (floor(lastPosition).toLong() + 1)
                        .coerceIn(firstFrame, sourceFrames - 1)
                    val frameCount = (lastFrame - firstFrame + 1).toInt()
                    val bytes = ByteArray(frameCount * frameSize)

                    input.seek(firstFrame * frameSize)
                    input.readFully(bytes)

                    val mono = ShortArray(frameCount)
                    for (frameIndex in 0 until frameCount) {
                        var sum = 0L
                        var offset = frameIndex * frameSize
                        repeat(sourceChannelCount) {
                            val sample = (
                                (bytes[offset + 1].toInt() shl 8) or
                                    (bytes[offset].toInt() and 0xff)
                                ).toShort()
                            sum += sample
                            offset += BYTES_PER_SAMPLE
                        }
                        mono[frameIndex] = (sum / sourceChannelCount).toShort()
                    }

                    val outputBytes = ByteArray(((outputEnd - outputStart) * BYTES_PER_SAMPLE).toInt())
                    for (outputIndex in outputStart until outputEnd) {
                        val position = outputIndex.toDouble() * sourceSampleRate / targetSampleRate
                        val leftFrame = floor(position).toLong()
                        val fraction = position - leftFrame
                        val leftOffset = (leftFrame - firstFrame).toInt().coerceIn(0, mono.lastIndex)
                        val left = mono[leftOffset].toInt()
                        val right = if (leftOffset + 1 < mono.size) {
                            mono[leftOffset + 1].toInt()
                        } else {
                            left
                        }
                        val sample = (left + (right - left) * fraction)
                            .roundToInt()
                            .coerceIn(MIN_SAMPLE, MAX_SAMPLE)
                        val outputOffset = ((outputIndex - outputStart) * BYTES_PER_SAMPLE).toInt()
                        outputBytes[outputOffset] = sample.toByte()
                        outputBytes[outputOffset + 1] = (sample shr 8).toByte()
                    }
                    output.write(outputBytes)
                    outputStart = outputEnd
                }
            }
        }
        return targetFrames
    }

    private const val TARGET_SAMPLE_RATE = 16_000
    private const val OUTPUT_BLOCK_FRAMES = 4_096L
    private const val BYTES_PER_SAMPLE = 2
    private const val MIN_SAMPLE = -32_768
    private const val MAX_SAMPLE = 32_767
}
