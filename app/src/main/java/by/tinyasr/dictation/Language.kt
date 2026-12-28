package by.tinyasr.dictation

enum class Language(val code: String, val modelAsset: String, val labelRes: Int) {
    BE("be", "be.tzf", R.string.language_be),
    RU("ru", "en-ru-uk.tzf", R.string.language_ru),
    EN("en", "en-ru-uk.tzf", R.string.language_en);

    companion object {
        fun fromCode(code: String?): Language =
            entries.firstOrNull { it.code == code } ?: BE
    }
}
