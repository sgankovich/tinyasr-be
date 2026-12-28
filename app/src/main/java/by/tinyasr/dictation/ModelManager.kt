package by.tinyasr.dictation

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

class ModelManager(context: Context) {
    data class ModelPaths(val belarusian: File, val multilingual: File, val vad: File)

    private val context = context.applicationContext
    private val modelDirectory = File(context.filesDir, "models")

    fun prepare(): ModelPaths {
        if (!modelDirectory.isDirectory && !modelDirectory.mkdirs()) {
            throw IOException("Cannot create model directory")
        }
        copyIfNeeded("be.tzf")
        copyIfNeeded("en-ru-uk.tzf")
        copyIfNeeded("silero_vad.onnx")
        return paths()
    }

    fun paths(): ModelPaths = ModelPaths(
        File(modelDirectory, "be.tzf"),
        File(modelDirectory, "en-ru-uk.tzf"),
        File(modelDirectory, "silero_vad.onnx")
    )

    private fun copyIfNeeded(name: String) {
        val assetPath = "models/$name"
        val expectedLength = context.assets.openFd(assetPath).use { it.length }
        val target = File(modelDirectory, name)
        if (target.isFile && target.length() == expectedLength) {
            return
        }

        val temporary = File(modelDirectory, "$name.tmp")
        try {
            context.assets.open(assetPath).use { input ->
                FileOutputStream(temporary).buffered(1024 * 1024).use { output ->
                    input.copyTo(output, bufferSize = 1024 * 1024)
                }
            }
            if (temporary.length() != expectedLength) {
                throw IOException("Incomplete model copy: $name")
            }
            if (target.exists() && !target.delete()) {
                throw IOException("Cannot replace model: $name")
            }
            if (!temporary.renameTo(target)) {
                throw IOException("Cannot activate model: $name")
            }
        } finally {
            if (temporary.exists()) {
                temporary.delete()
            }
        }
    }
}
