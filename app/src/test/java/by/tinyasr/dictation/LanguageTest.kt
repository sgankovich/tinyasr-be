package by.tinyasr.dictation

import org.junit.Assert.assertEquals
import org.junit.Test

class LanguageTest {
    @Test
    fun restoresSupportedLanguage() {
        assertEquals(Language.BE, Language.fromCode("be"))
        assertEquals(Language.RU, Language.fromCode("ru"))
        assertEquals(Language.EN, Language.fromCode("en"))
    }

    @Test
    fun fallsBackToBelarusian() {
        assertEquals(Language.BE, Language.fromCode(null))
        assertEquals(Language.BE, Language.fromCode("unknown"))
    }

    @Test
    fun selectsCorrectModel() {
        assertEquals("be.tzf", Language.BE.modelAsset)
        assertEquals("en-ru-uk.tzf", Language.RU.modelAsset)
        assertEquals("en-ru-uk.tzf", Language.EN.modelAsset)
        assertEquals("be", Language.BE.code)
        assertEquals("ru", Language.RU.code)
        assertEquals("en", Language.EN.code)
    }
}
