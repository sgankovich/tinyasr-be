package by.tinyasr.dictation

import java.util.Locale

enum class UiLocale(val languageTag: String?, val labelRes: Int) {
    SYSTEM(null, R.string.settings_ui_language_system),
    BE("be", R.string.settings_ui_language_be),
    EN("en", R.string.settings_ui_language_en);

    companion object {
        fun fromLanguageTags(tags: String?): UiLocale {
            val normalized = tags?.trim().orEmpty()
            if (normalized.isEmpty()) {
                return SYSTEM
            }
            val primaryTag = normalized.substringBefore(',').trim()
            val language = primaryTag
                .substringBefore('-')
                .substringBefore('_')
                .lowercase(Locale.ROOT)
            return when (language) {
                "en" -> EN
                "be" -> BE
                else -> BE
            }
        }

        fun toLanguageTags(locale: UiLocale): String = locale.languageTag.orEmpty()
    }
}
