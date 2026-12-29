package by.tinyasr.dictation

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.ceil
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class PcmFileConverterTest {
    private lateinit var sourceFile: File
    private lateinit var targetFile: File

    @Before
    fun createFiles() {
        sourceFile = File.createTempFile("pcm-source-", ".pcm")
        targetFile = File.createTempFile("pcm-target-", ".pcm")
    }

    @After
    fun deleteFiles() {
        sourceFile.delete()
        targetFile.delete()
    }

    @Test
    fun passesThroughMonoPcm() {
        val samples = shortArrayOf(-32_768, -1_000, 0, 1_000, 32_767)
        writeSamples(samples)

        val result = PcmFileConverter.convert(sourceFile, 16_000, 1, targetFile)

        assertEquals(samples.size.toLong(), result)
        assertArrayEquals(samples, readSamples())
    }

    @Test
    fun averagesStereoChannels() {
        writeSamples(shortArrayOf(100, 300, -1_000, 1_000, 32_767, 32_767))

        PcmFileConverter.convert(sourceFile, 16_000, 2, targetFile)

        assertArrayEquals(shortArrayOf(200, 0, 32_767), readSamples())
    }

    @Test
    fun linearlyUpsamplesMono() {
        writeSamples(shortArrayOf(0, 1_000, 0, -1_000))

        val result = PcmFileConverter.convert(sourceFile, 8_000, 1, targetFile)

        assertEquals(8L, result)
        assertArrayEquals(
            shortArrayOf(0, 500, 1_000, 500, 0, -500, -1_000, -1_000),
            readSamples()
        )
    }

    @Test
    fun downsamplesAcrossBlockBoundaries() {
        writeSamples(ShortArray(20_000) { 1_000 })

        val result = PcmFileConverter.convert(sourceFile, 44_100, 1, targetFile)
        val samples = readSamples()

        assertEquals(ceil(20_000.0 * 16_000 / 44_100).toLong(), result)
        assertEquals(result.toInt(), samples.size)
        assertTrue(samples.all { it == 1_000.toShort() })
    }

    @Test(expected = IOException::class)
    fun rejectsIncompletePcmFrame() {
        sourceFile.writeBytes(byteArrayOf(1, 2, 3))

        PcmFileConverter.convert(sourceFile, 16_000, 1, targetFile)
    }

    private fun writeSamples(samples: ShortArray) {
        FileOutputStream(sourceFile).buffered().use { output ->
            for (sample in samples) {
                output.write(sample.toInt() and 0xff)
                output.write((sample.toInt() shr 8) and 0xff)
            }
        }
    }

    private fun readSamples(): ShortArray {
        val bytes = targetFile.readBytes()
        assertEquals(0, bytes.size % 2)
        return ShortArray(bytes.size / 2) { index ->
            ((bytes[index * 2 + 1].toInt() shl 8) or
                (bytes[index * 2].toInt() and 0xff)).toShort()
        }
    }
}
