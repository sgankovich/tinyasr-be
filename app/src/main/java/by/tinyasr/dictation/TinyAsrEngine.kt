package by.tinyasr.dictation

import android.content.Context
import java.io.File

class TinyAsrEngine(context: Context) {
    private val modelManager = ModelManager(context)

    fun prepareModels() {
        modelManager.prepare()
    }

    fun transcribe(language: Language, pcmFile: File): String {
        val paths = modelManager.prepare()
        val model = when (language) {
            Language.BE -> paths.belarusian
            Language.RU, Language.EN -> paths.multilingual
        }
        val bytes = nativeTranscribe(
            model.absolutePath,
            paths.vad.absolutePath,
            pcmFile.absolutePath,
            language.code
        )
        return String(bytes, Charsets.UTF_8)
    }

    private external fun nativeTranscribe(
        modelPath: String,
        vadPath: String,
        pcmPath: String,
        language: String
    ): ByteArray

    companion object {
        init {
            System.loadLibrary("tinyasr_dictation_jni")
        }
    }
}
