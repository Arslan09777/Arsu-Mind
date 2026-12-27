package app.arsumind.android.core.design

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

enum class ThemeMode(val id: String) {
    SYSTEM("system"),
    LIGHT("light"),
    MIDNIGHT("midnight"),
    AMOLED("amoled");

    companion object {
        fun fromId(id: String?): ThemeMode = entries.firstOrNull { it.id == id } ?: MIDNIGHT
    }
}

@Immutable
data class ArsuColors(
    val canvas: Color,
    val surface: Color,
    val raisedSheet: Color,
    val userBubble: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val primary: Color,
    val onPrimary: Color,
    val cyanFocus: Color,
    val freeSuccess: Color,
    val limitedWarning: Color,
    val errorBlocked: Color,
    val divider: Color,
    val codeBackground: Color,
    val isDark: Boolean
)

val MidnightColors = ArsuColors(
    canvas = Color(0xFF0B0D18),
    surface = Color(0xFF141729),
    raisedSheet = Color(0xFF1E2237),
    userBubble = Color(0xFF292346),
    primaryText = Color(0xFFF5F5FF),
    secondaryText = Color(0xFFBCC1D8),
    primary = Color(0xFFA99BFF),
    onPrimary = Color(0xFF17102F),
    cyanFocus = Color(0xFF52E3EA),
    freeSuccess = Color(0xFF62E6B1),
    limitedWarning = Color(0xFFFFD17C),
    errorBlocked = Color(0xFFFF929F),
    divider = Color(0xFF30354B),
    codeBackground = Color(0xFF090B14),
    isDark = true
)

val LightColors = ArsuColors(
    canvas = Color(0xFFF7F8FC),
    surface = Color(0xFFFFFFFF),
    raisedSheet = Color(0xFFECEEFA),
    userBubble = Color(0xFFEAE5FF),
    primaryText = Color(0xFF17182B),
    secondaryText = Color(0xFF545B75),
    primary = Color(0xFF5941C6),
    onPrimary = Color(0xFFFFFFFF),
    cyanFocus = Color(0xFF006A73),
    freeSuccess = Color(0xFF086846),
    limitedWarning = Color(0xFF855000),
    errorBlocked = Color(0xFFAE193B),
    divider = Color(0xFFD6D9E6),
    codeBackground = Color(0xFFF0F2FA),
    isDark = false
)

val AmoledColors = ArsuColors(
    canvas = Color(0xFF000000),
    surface = Color(0xFF0C0C12),
    raisedSheet = Color(0xFF181820),
    userBubble = Color(0xFF241E3E),
    primaryText = Color(0xFFF5F5FF),
    secondaryText = Color(0xFFBCC1D8),
    primary = Color(0xFFA99BFF),
    onPrimary = Color(0xFF17102F),
    cyanFocus = Color(0xFF52E3EA),
    freeSuccess = Color(0xFF62E6B1),
    limitedWarning = Color(0xFFFFD17C),
    errorBlocked = Color(0xFFFF929F),
    divider = Color(0xFF30303C),
    codeBackground = Color(0xFF0D0D13),
    isDark = true
)

val LocalArsuColors = staticCompositionLocalOf { MidnightColors }
