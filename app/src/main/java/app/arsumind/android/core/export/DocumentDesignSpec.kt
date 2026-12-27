package app.arsumind.android.core.export

import kotlinx.serialization.Serializable

@Serializable
enum class DocFontFamily(val label: String, val cssStack: String) {
    SANS("Sans", "'Inter', 'Noto Sans', 'Roboto', Arial, sans-serif"),
    SERIF("Serif", "'Georgia', 'Noto Serif', 'Times New Roman', serif"),
    MONO("Mono", "'JetBrains Mono', 'Roboto Mono', monospace")
}

@Serializable
enum class DocPageSize(val label: String, val widthMils: Int, val heightMils: Int, val cssSize: String) {
    A4("A4", 8268, 11693, "A4"),
    LETTER("Letter", 8500, 11000, "Letter")
}

@Serializable
enum class DocOrientation(val label: String, val css: String) {
    PORTRAIT("Portrait", "portrait"),
    LANDSCAPE("Landscape", "landscape")
}

@Serializable
enum class DocThemePreset(
    val label: String,
    val primaryHex: String,
    val accentHex: String,
    val bgHex: String,
    val textHex: String,
    val cardHex: String
) {
    MODERN("Modern", "#6C4DFF", "#00B8D4", "#FFFFFF", "#181B2C", "#F4F6FF"),
    CORPORATE("Corporate", "#0F2B5B", "#2D6CDF", "#FFFFFF", "#1A2230", "#F2F5FA"),
    MINIMAL("Minimal", "#1F2937", "#4B5563", "#FFFFFF", "#111827", "#F9FAFB"),
    EMERALD("Emerald", "#047857", "#10B981", "#FFFFFF", "#0F241D", "#ECFDF5"),
    SUNSET("Sunset", "#C2410C", "#F59E0B", "#FFFFFF", "#2A160B", "#FFF7ED"),
    MIDNIGHT("Midnight", "#A78BFA", "#45E6DC", "#0B0D18", "#F5F5FF", "#16192B")
}

/**
 * Editable, code-driven design specification for PDF, Word, Excel, and PowerPoint exports.
 * Every color, font, margin, page size, header/footer, and watermark is dynamically controllable
 * by either the AI agent or the user inside Document Studio.
 */
@Serializable
data class DocumentDesignSpec(
    val title: String = "Untitled Document",
    val subtitle: String = "",
    val author: String = "",
    val primaryColorHex: String = DocThemePreset.MODERN.primaryHex,
    val accentColorHex: String = DocThemePreset.MODERN.accentHex,
    val backgroundColorHex: String = DocThemePreset.MODERN.bgHex,
    val textColorHex: String = DocThemePreset.MODERN.textHex,
    val cardColorHex: String = DocThemePreset.MODERN.cardHex,
    val fontFamily: DocFontFamily = DocFontFamily.SANS,
    val fontSizePt: Int = 11,
    val pageSize: DocPageSize = DocPageSize.A4,
    val orientation: DocOrientation = DocOrientation.PORTRAIT,
    val marginMm: Int = 14,
    val showCoverPage: Boolean = false,
    val showPageNumbers: Boolean = true,
    val headerText: String = "",
    val footerText: String = "",
    val watermarkText: String = ""
) {
    fun withPreset(preset: DocThemePreset): DocumentDesignSpec = copy(
        primaryColorHex = preset.primaryHex,
        accentColorHex = preset.accentHex,
        backgroundColorHex = preset.bgHex,
        textColorHex = preset.textHex,
        cardColorHex = preset.cardHex
    )

    companion object {
        private val hexRegex = Regex("^#[0-9A-Fa-f]{6}$")

        fun safeHex(raw: String, fallback: String): String {
            val cleaned = raw.trim().let { if (it.startsWith("#")) it else "#$it" }
            return if (hexRegex.matches(cleaned)) cleaned.uppercase() else fallback
        }
    }
}
