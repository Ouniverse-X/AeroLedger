package cn.edu.buaa.ledger.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val CampusBlue = Color(0xFF1F73D2)
enum class ThemeColor(val key: String, val label: String, val start: Color, val end: Color,
    val darkAccent: Color, val container: Color, val darkContainer: Color) {
    RED("red", "红", Color(0xFFB83248), Color(0xFF7C2038), Color(0xFFFFB1BD), Color(0xFFFCE8EC), Color(0xFF632B3A)),
    ORANGE("orange", "橙", Color(0xFFA84D13), Color(0xFF76330B), Color(0xFFFFBA8F), Color(0xFFFFEADB), Color(0xFF61371F)),
    GREEN("green", "绿", Color(0xFF21734C), Color(0xFF164D35), Color(0xFF86D8AF), Color(0xFFDFF3E8), Color(0xFF234C39)),
    TEAL("teal", "青", Color(0xFF087780), Color(0xFF07505B), Color(0xFF80D5DF), Color(0xFFDDF3F5), Color(0xFF194B52)),
    BLUE("blue", "蓝", Color(0xFF1F73D2), Color(0xFF1453A3), Color(0xFF96BFFF), Color(0xFFE5F1FF), Color(0xFF203C69)),
    PURPLE("purple", "紫", Color(0xFF7443AF), Color(0xFF4C2A7B), Color(0xFFD3B5FF), Color(0xFFF0E7FC), Color(0xFF493166));

    companion object { fun fromKey(key: String) = entries.firstOrNull { it.key == key } ?: BLUE }
}

val IncomeWarm = ThemeColor.ORANGE.start
val ExpenseBlue = ThemeColor.BLUE.start
private val Light = lightColorScheme(primary = CampusBlue, onPrimary = Color.White,
    primaryContainer = ThemeColor.BLUE.container, onPrimaryContainer = ThemeColor.BLUE.end,
    secondary = IncomeWarm, secondaryContainer = ThemeColor.ORANGE.container, onSecondaryContainer = ThemeColor.ORANGE.end,
    background = Color(0xFFF2F7FE), onBackground = Color(0xFF172B4D),
    surface = Color.White, onSurface = Color(0xFF172B4D), surfaceVariant = Color(0xFFEDF4FC),
    onSurfaceVariant = Color(0xFF62758F), outline = Color(0xFF8294AB), outlineVariant = Color(0xFFDDEAF8),
    error = ThemeColor.RED.start, onError = Color.White, errorContainer = ThemeColor.RED.container, onErrorContainer = ThemeColor.RED.end)
private val Dark = darkColorScheme(primary = ThemeColor.BLUE.darkAccent, onPrimary = ThemeColor.BLUE.end,
    primaryContainer = ThemeColor.BLUE.darkContainer, onPrimaryContainer = ThemeColor.BLUE.container,
    secondary = ThemeColor.ORANGE.darkAccent, onSecondary = ThemeColor.ORANGE.end, secondaryContainer = ThemeColor.ORANGE.darkContainer, onSecondaryContainer = ThemeColor.ORANGE.container,
    background = Color(0xFF101827), onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF1A2538), onSurface = Color(0xFFF1F5F9), surfaceVariant = Color(0xFF253248),
    onSurfaceVariant = Color(0xFFB6C2D2), outline = Color(0xFF8A98B0), outlineVariant = Color(0xFF314058),
    error = ThemeColor.RED.darkAccent, onError = ThemeColor.RED.end, errorContainer = ThemeColor.RED.darkContainer, onErrorContainer = ThemeColor.RED.container)

val LedgerTypography = Typography(
    displayLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    displayMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    displaySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 23.sp, lineHeight = 31.sp, fontWeight = FontWeight.Bold),
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 20.sp, lineHeight = 28.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 18.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 19.sp, lineHeight = 27.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 17.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 16.sp, lineHeight = 25.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 22.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 12.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 13.sp, lineHeight = 19.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontFamily = FontFamily.SansSerif, fontSize = 11.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium)
)

val LocalThemeColor = compositionLocalOf { ThemeColor.BLUE }

@Composable fun LedgerTheme(mode: String = "system", colorKey: String = "blue", content: @Composable () -> Unit) {
    val dark = mode == "dark" || mode == "system" && isSystemInDarkTheme()
    val accent = ThemeColor.fromKey(colorKey)
    // Both display modes use the same saturated theme color.
    val colors = if (dark)
        Dark.copy(primary=accent.start, onPrimary=Color.White,
            primaryContainer=accent.darkContainer, onPrimaryContainer=accent.container)
    else
        Light.copy(primary=accent.start, onPrimary=Color.White,
            primaryContainer=accent.container, onPrimaryContainer=accent.end)
    CompositionLocalProvider(LocalThemeColor provides accent) {
        MaterialTheme(colorScheme=colors, typography=LedgerTypography, content=content)
    }
}
