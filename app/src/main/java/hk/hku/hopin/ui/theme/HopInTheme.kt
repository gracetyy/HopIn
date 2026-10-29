package hk.hku.hopin.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Plum = Color(0xFF160B29)
val MutedPurple = Color(0xFF6A568B)
val Lavender = Color(0xFFF7F4FF)
val SoftPurple = Color(0xFFEEE7FF)
val Golden = Color(0xFFFFC53E)
val ActiveGold = Color(0xFFFFA800)
val GoodGreen = Color(0xFF35662D)
val SoftGreen = Color(0xFFE6F5E0)
val SoftRose = Color(0xFFFFE9EE)

private val Colors = lightColorScheme(
    primary = Color(0xFF674289), onPrimary = Color.White,
    primaryContainer = Golden, onPrimaryContainer = Plum,
    secondary = MutedPurple, secondaryContainer = SoftPurple,
    background = Lavender, onBackground = Plum,
    surface = Color.White, onSurface = Plum,
    surfaceDim = Color.White, surfaceBright = Color.White,
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White, surfaceTint = Color.Transparent,
    surfaceVariant = SoftPurple, onSurfaceVariant = MutedPurple,
    outline = Color(0xFFD9CDE9), error = Color(0xFFAB2448),
)

private val Type = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 35.sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 25.sp),
    titleMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Bold, fontSize = 15.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    labelLarge = TextStyle(fontFamily = FontFamily.SansSerif, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
)

@Composable
fun HopInTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = Type, content = content)
}
