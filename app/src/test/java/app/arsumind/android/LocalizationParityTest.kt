package app.arsumind.android

import app.arsumind.android.core.design.EnglishStringsMap
import app.arsumind.android.core.design.HinglishStringsMap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalizationParityTest {
    private val placeholderRegex = Regex("""%\d+\$[sd]""")

    @Test
    fun englishAndHinglishHaveExactSameKeys() {
        val missingInHinglish = EnglishStringsMap.keys - HinglishStringsMap.keys
        val extraInHinglish = HinglishStringsMap.keys - EnglishStringsMap.keys
        assertTrue("Missing Hinglish keys: $missingInHinglish", missingInHinglish.isEmpty())
        assertTrue("Extra Hinglish keys: $extraInHinglish", extraInHinglish.isEmpty())
    }

    @Test
    fun noBlankValuesAndMatchingPlaceholders() {
        EnglishStringsMap.forEach { (key, enVal) ->
            val hlVal = HinglishStringsMap[key]
            assertTrue("Blank EN value for $key", enVal.isNotBlank())
            assertTrue("Blank HINGLISH value for $key", !hlVal.isNullOrBlank())

            val enPlaceholders = placeholderRegex.findAll(enVal).map { it.value }.toList().sorted()
            val hlPlaceholders = placeholderRegex.findAll(hlVal!!).map { it.value }.toList().sorted()
            assertEquals("Placeholder mismatch for key '$key'", enPlaceholders, hlPlaceholders)
        }
    }
}
