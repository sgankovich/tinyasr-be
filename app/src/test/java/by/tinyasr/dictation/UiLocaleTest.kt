package by.tinyasr.dictation

import org.junit.Assert.assertEquals
import org.junit.Test

class UiLocaleTest {
    @Test
    fun emptyOrNullTagsResolveToSystem() {
        assertEquals(UiLocale.SYSTEM, UiLocale.fromLanguageTags(null))
        assertEquals(UiLocale.SYSTEM, UiLocale.fromLanguageTags(""))
        assertEquals(UiLocale.SYSTEM, UiLocale.fromLanguageTags("   "))
        assertEquals("", UiLocale.toLanguageTags(UiLocale.SYSTEM))
    }

    @Test
    fun explicitBeAndEnRoundTrip() {
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("be"))
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("be-BY"))
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("be,en"))
        assertEquals(UiLocale.EN, UiLocale.fromLanguageTags("en"))
        assertEquals(UiLocale.EN, UiLocale.fromLanguageTags("en-US"))
        assertEquals(UiLocale.EN, UiLocale.fromLanguageTags("en-GB,be"))
        assertEquals("be", UiLocale.toLanguageTags(UiLocale.BE))
        assertEquals("en", UiLocale.toLanguageTags(UiLocale.EN))
    }

    @Test
    fun unsupportedLocaleTagFallsBackToBe() {
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("ru"))
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("ru-RU"))
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("pl-PL"))
        assertEquals(UiLocale.BE, UiLocale.fromLanguageTags("de"))
    }

    @Test
    fun exposesExpectedLabelResources() {
        assertEquals(R.string.settings_ui_language_system, UiLocale.SYSTEM.labelRes)
        assertEquals(R.string.settings_ui_language_be, UiLocale.BE.labelRes)
        assertEquals(R.string.settings_ui_language_en, UiLocale.EN.labelRes)
    }
}
