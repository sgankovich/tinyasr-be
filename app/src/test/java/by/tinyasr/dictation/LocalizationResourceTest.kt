package by.tinyasr.dictation

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element

class LocalizationResourceTest {
    private val appDir: File by lazy {
        val cwd = File(System.getProperty("user.dir") ?: ".")
        if (File(cwd, "src/main/res").isDirectory) cwd else File(cwd, "app")
    }

    private val resDir: File get() = File(appDir, "src/main/res")

    @Test
    fun russianUiStringsAreRemoved() {
        assertFalse(
            "values-ru/strings.xml must not exist",
            File(resDir, "values-ru/strings.xml").exists()
        )
    }

    @Test
    fun localesConfigListsOnlyBeAndEn() {
        val localesFile = File(resDir, "xml/locales_config.xml")
        assertTrue("xml/locales_config.xml must exist", localesFile.isFile)
        val doc = parseXml(localesFile)
        val nodes = doc.getElementsByTagName("locale")
        val names = (0 until nodes.length).map { index ->
            val element = nodes.item(index) as Element
            element.getAttributeNS("http://schemas.android.com/apk/res/android", "name")
        }
        assertEquals(listOf("be", "en"), names)
    }

    @Test
    fun belarusianAndEnglishResourcesHaveMatchingKeysAndExpectedCopy() {
        val beFile = File(resDir, "values/strings.xml")
        val enFile = File(resDir, "values-en/strings.xml")
        val constantsFile = File(resDir, "values/constants.xml")
        assertTrue("values/constants.xml must exist", constantsFile.isFile)

        val beStrings = readStrings(beFile)
        val enStrings = readStrings(enFile)
        val constants = readStrings(constantsFile)

        assertTrue(
            "values/strings.xml must not declare translatable=\"false\" entries; put them in values/constants.xml",
            beStrings.values.none { !it.translatable }
        )
        assertTrue(
            "values-en/strings.xml must not declare translatable=\"false\" entries",
            enStrings.values.none { !it.translatable }
        )
        assertTrue(
            "values/constants.xml entries must be translatable=\"false\"",
            constants.isNotEmpty() && constants.values.all { !it.translatable }
        )

        assertEquals(beStrings.keys, enStrings.keys)
        assertFalse("status_error must be removed", beStrings.containsKey("status_error"))
        assertFalse("status_error must be removed", enStrings.containsKey("status_error"))

        // Brand & primary copy (BE)
        assertEquals("Гукай", beStrings.getValue("app_name").value)
        assertEquals("Гук", beStrings.getValue("app_header_prefix").value)
        assertEquals("Голас у тэкст", beStrings.getValue("app_subtitle").value)
        assertEquals("Афлайн", beStrings.getValue("chip_offline").value)
        assertEquals("Пачаць запіс", beStrings.getValue("record").value)
        assertEquals("Руская", beStrings.getValue("language_ru").value)
        assertEquals("Распазнаванне на прыладзе…", beStrings.getValue("status_recognizing").value)
        assertFalse(
            "Belarusian strings should use consistent 'аўдыя' spelling",
            beStrings.values.any { it.value.contains("аўдыё", ignoreCase = true) }
        )

        // Brand & primary copy (EN)
        assertEquals("Huk.ai", enStrings.getValue("app_name").value)
        assertEquals("Huk", enStrings.getValue("app_header_prefix").value)
        assertEquals("Speech to text", enStrings.getValue("app_subtitle").value)
        assertEquals("Offline", enStrings.getValue("chip_offline").value)
        assertEquals("Start recording", enStrings.getValue("record").value)
        assertEquals("Russian", enStrings.getValue("language_ru").value)

        // Shared non-translatable constants
        assertEquals(".ai", constants.getValue("app_header_suffix").value)
        assertEquals("Беларуская", constants.getValue("settings_ui_language_be").value)
        assertEquals("English", constants.getValue("settings_ui_language_en").value)
        assertEquals("%1\$s · %2\$s", constants.getValue("counter_format").value)

        // TinyASR · ARM64 moved to settings_about and absent from app_subtitle
        assertTrue(beStrings.getValue("settings_about").value.contains("TinyASR · ARM64"))
        assertTrue(enStrings.getValue("settings_about").value.contains("TinyASR · ARM64"))
        assertFalse(beStrings.getValue("app_subtitle").value.contains("TinyASR"))
        assertFalse(enStrings.getValue("app_subtitle").value.contains("TinyASR"))

        // Plurals parity & quantities
        val bePlurals = readPlurals(beFile)
        val enPlurals = readPlurals(enFile)
        assertEquals(bePlurals.keys, enPlurals.keys)
        assertEquals(setOf("word_count", "char_count"), bePlurals.keys)
        bePlurals.values.forEach { quantities ->
            assertEquals(setOf("one", "few", "many", "other"), quantities)
        }
        enPlurals.values.forEach { quantities ->
            assertEquals(setOf("one", "other"), quantities)
        }
    }

    @Test
    fun generatedBelarusianStringsMatchCanonicalSource() {
        val beFile = File(resDir, "values/strings.xml")
        val generatedBeFile = File(appDir, "build/generated/res/beStrings/values-be/strings.xml")
        assertTrue(
            "Generated values-be/strings.xml must exist at ${generatedBeFile.path}",
            generatedBeFile.isFile
        )
        assertEquals(beFile.readText(), generatedBeFile.readText())
    }

    private data class StringEntry(val value: String, val translatable: Boolean)

    private fun parseXml(file: File) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
    }.newDocumentBuilder().parse(file)

    private fun readStrings(file: File): Map<String, StringEntry> {
        val doc = parseXml(file)
        val nodes = doc.getElementsByTagName("string")
        return buildMap {
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                val name = element.getAttribute("name")
                val translatable = element.getAttribute("translatable") != "false"
                put(name, StringEntry(element.textContent, translatable))
            }
        }
    }

    private fun readPlurals(file: File): Map<String, Set<String>> {
        val doc = parseXml(file)
        val nodes = doc.getElementsByTagName("plurals")
        return buildMap {
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                val name = element.getAttribute("name")
                val items = element.getElementsByTagName("item")
                val quantities = (0 until items.length).map { idx ->
                    (items.item(idx) as Element).getAttribute("quantity")
                }.toSet()
                put(name, quantities)
            }
        }
    }
}
