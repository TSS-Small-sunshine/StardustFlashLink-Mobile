package top.tssplus.stardustflashlink.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 品牌色板。
 *
 * 2.0.2.0 起 UI 对齐移动端设计语言（参照 FlClash）：浅灰底 + 纯白大圆角卡片 + 单一蓝色强调色，
 * 所以**关掉动态取色** —— 动态色会让「卡片/强调色」随壁纸漂移，和参照设计走不到一起。
 * 主色沿用 PC Web UI 的 #0071e3 家族，移动端取更亮的 #0A84FF 作为可点元素色。
 */
internal val BrandBlue = Color(0xFF0A84FF)
internal val BrandBluePressed = Color(0xFF0060DF)
internal val BrandBlueSoft = Color(0xFFE7F0FF)
internal val BgLight = Color(0xFFF2F3F5)
internal val BgDark = Color(0xFF0B0B0F)
internal val CardLight = Color(0xFFFFFFFF)
internal val CardDark = Color(0xFF17181C)
internal val TextPrimaryLight = Color(0xFF111318)
internal val TextSecondaryLight = Color(0xFF5B6470)
internal val TextPrimaryDark = Color(0xFFE8EAED)
internal val TextSecondaryDark = Color(0xFF9AA0A6)
internal val OutlineLight = Color(0xFFDDE1E6)
internal val OutlineDark = Color(0xFF33363B)

private val LightColors = lightColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = BrandBlueSoft,
    onPrimaryContainer = Color(0xFF003A75),
    secondary = Color(0xFF4B5563),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFECEEF1),
    onSecondaryContainer = Color(0xFF1F2937),
    tertiary = Color(0xFF1E7F3C),
    background = BgLight,
    onBackground = TextPrimaryLight,
    surface = CardLight,
    onSurface = TextPrimaryLight,
    surfaceVariant = Color(0xFFECEEF1),
    onSurfaceVariant = TextSecondaryLight,
    outline = OutlineLight,
    outlineVariant = Color(0xFFEDEFF2),
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFFDE7E7),
    onErrorContainer = Color(0xFF410E0B),
)

private val DarkColors = darkColorScheme(
    primary = BrandBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0B2A4A),
    onPrimaryContainer = Color(0xFFCFE3FF),
    secondary = Color(0xFFAEB6C2),
    onSecondary = Color(0xFF1F2937),
    secondaryContainer = Color(0xFF232529),
    onSecondaryContainer = Color(0xFFE8EAED),
    tertiary = Color(0xFF7ADB95),
    background = BgDark,
    onBackground = TextPrimaryDark,
    surface = CardDark,
    onSurface = TextPrimaryDark,
    surfaceVariant = Color(0xFF232529),
    onSurfaceVariant = TextSecondaryDark,
    outline = OutlineDark,
    outlineVariant = Color(0xFF262A2F),
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF3B1210),
    onErrorContainer = Color(0xFFFFDAD6),
)

/** 标题更重、间距更松（大圆角卡片需要更「厚」的字重撑住版面）。 */
private val AppTypography = Typography(
    headlineLarge = TextStyle(fontSize = 32.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
    titleSmall = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.Medium),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Medium),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.Medium),
)

/** 大圆角：卡片 24dp、小控件 12dp、药丸 99dp。 */
private val AppShapes = Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(28.dp),
)

/**
 * 主题入口。
 *
 * [themeMode] 是 Prefs.themeMode 的三态（system / light / dark），
 * 与 FlClash 的「主题」设置同义；由 AppScaffold 读取并包住整个界面。
 */
@Composable
fun StardustTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        shapes = AppShapes,
        content = content,
    )
}