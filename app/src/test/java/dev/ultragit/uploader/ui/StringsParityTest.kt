package dev.ultragit.uploader.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The app ships three locales. A key that exists only in `values/` silently falls back to English
 * inside an Arabic screen, and a translated `%1$s` that became `%1$d` throws at runtime. Both are
 * cheap to catch here and invisible in review.
 */
class StringsParityTest {

    private val res = File("src/main/res")
    private val base = read("values")

    @Test
    fun `every string exists in every locale`() {
        locales().forEach { locale ->
            val missing = base.keys - read(locale).keys
            assertTrue("$locale is missing ${missing.size} strings: ${missing.take(8)}", missing.isEmpty())
        }
    }

    @Test
    fun `format specifiers survive translation`() {
        locales().forEach { locale ->
            val translated = read(locale)
            base.forEach { (key, value) ->
                val there = translated[key] ?: return@forEach
                assertEquals("$locale/$key changes its arguments", specifiers(value), specifiers(there))
            }
        }
    }

    @Test
    fun `no locale carries a key the base does not`() {
        locales().forEach { locale ->
            val extra = read(locale).keys - base.keys
            assertTrue("$locale has orphan keys: ${extra.take(8)}", extra.isEmpty())
        }
    }

    private fun locales(): List<String> =
        res.listFiles().orEmpty()
            // `values-night` and `values-v31` are qualifiers, not locales; only languages count.
            .filter { it.isDirectory && LOCALE.matches(it.name) }
            .map { it.name }
            .sorted()

    private companion object {
        val LOCALE = Regex("""values-[a-z]{2}(-r[A-Z]{2})?""")
    }

    private fun read(folder: String): Map<String, String> {
        val file = File(res, "$folder/strings.xml")
        if (!file.exists()) return emptyMap()
        val text = file.readText()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(text)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun specifiers(value: String): List<String> =
        Regex("""%(\d+\$)?[-#+ 0,(]*\d*(?:\.\d+)?([a-zA-Z])""")
            .findAll(value)
            .map { it.groupValues[1] + it.groupValues[2] }
            .sorted()
            .toList()
}
