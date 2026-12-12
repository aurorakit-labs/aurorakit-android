package com.quaytaphoa.app.designsystem

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Design tokens by ROLE. Default palette: **Aqua 2027** (chốt 12/12/2026,
 * khớp README iOS trên GitHub). Handoff mục 2 từng ghi bảng xanh dương 2027;
 * quyết định Aqua thay thế bảng đó. Token tổ chức theo vai trò nên đổi bảng
 * màu chỉ cần sửa object palette bên dưới ([Palette2027Blue] giữ làm phương án dự phòng).
 */
data class QthTokens(
    val scanZone: Color,
    val accentWarm: Color,
    val success: Color,
    val selectedBackground: Color,
    val selectedContent: Color,
)

object Palette2027Aqua {
    // Light
    val canvas = Color(0xFFF3F8F6)
    val surface = Color(0xFFFFFFFF)
    val ink = Color(0xFF142F2B)
    val muted = Color(0xFF496560)
    val primary = Color(0xFF075D56)
    val brand = Color(0xFF7DDBD0)
    val brandSoft = Color(0xFFD8F3EB)
    val success = Color(0xFF177245)
    val error = Color(0xFFB42318)
    val border = Color(0xFFD7E4DE)
    val warning = Color(0xFF8A5A00)
    val night = Color(0xFF122420)
    // Dark
    val darkCanvas = Color(0xFF111521)
    val darkSurface = Color(0xFF182824)
    val darkInk = Color(0xFFE6F1EC)
    val darkMuted = Color(0xFF9FB3AA)
    val darkPrimary = Color(0xFF7DDBD0)
    val darkAccent = Color(0xFF244A43)
    val darkSuccess = Color(0xFF5FD08A)
    val darkError = Color(0xFFFF9B8F)
    val darkBorder = Color(0xFF2B3F38)
}

/** Alternative blue 2027 tokens from handoff section 2 (kept for one-place swap). */
object Palette2027Blue {
    val lightBg = Color(0xFFF5F6F2)
    val lightPrimary = Color(0xFF2638BB)
    val scanZone = Color(0xFF172266)
    val accentWarm = Color(0xFFFFAC70)
}

private val LightScheme = lightColorScheme(
    primary = Palette2027Aqua.primary,
    onPrimary = Color.White,
    primaryContainer = Palette2027Aqua.brandSoft,
    onPrimaryContainer = Palette2027Aqua.primary,
    secondary = Palette2027Aqua.primary,
    background = Palette2027Aqua.canvas,
    onBackground = Palette2027Aqua.ink,
    surface = Palette2027Aqua.surface,
    onSurface = Palette2027Aqua.ink,
    onSurfaceVariant = Palette2027Aqua.muted,
    surfaceVariant = Palette2027Aqua.brandSoft,
    error = Palette2027Aqua.error,
    outline = Palette2027Aqua.border,
    outlineVariant = Palette2027Aqua.border,
)

private val DarkScheme = darkColorScheme(
    primary = Palette2027Aqua.darkPrimary,
    onPrimary = Palette2027Aqua.night,
    primaryContainer = Palette2027Aqua.darkAccent,
    onPrimaryContainer = Palette2027Aqua.darkPrimary,
    secondary = Palette2027Aqua.darkPrimary,
    background = Palette2027Aqua.darkCanvas,
    onBackground = Palette2027Aqua.darkInk,
    surface = Palette2027Aqua.darkSurface,
    onSurface = Palette2027Aqua.darkInk,
    onSurfaceVariant = Palette2027Aqua.darkMuted,
    surfaceVariant = Palette2027Aqua.darkAccent,
    error = Palette2027Aqua.darkError,
    outline = Palette2027Aqua.darkBorder,
    outlineVariant = Palette2027Aqua.darkBorder,
)

val LocalQthTokens = staticCompositionLocalOf {
    QthTokens(
        scanZone = Palette2027Aqua.night,
        accentWarm = Palette2027Aqua.brand,
        success = Palette2027Aqua.success,
        selectedBackground = Palette2027Aqua.brandSoft,
        selectedContent = Palette2027Aqua.primary,
    )
}

private val AppTypography = Typography(
    bodyLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 14.sp, lineHeight = 20.sp),
    bodySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 13.sp, lineHeight = 18.sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Default, fontSize = 22.sp, fontWeight = FontWeight.Bold),
    titleMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 17.sp, fontWeight = FontWeight.SemiBold),
    headlineMedium = TextStyle(fontFamily = FontFamily.Default, fontSize = 28.sp, fontWeight = FontWeight.Bold),
    displaySmall = TextStyle(fontFamily = FontFamily.Default, fontSize = 34.sp, fontWeight = FontWeight.Bold),
)

@Composable
fun QuayTapHoaTheme(
    themeMode: String = "system",
    content: @Composable () -> Unit,
) {
    val dark = when (themeMode) {
        "dark" -> true
        "light" -> false
        else -> isSystemInDarkTheme()
    }
    val tokens = if (dark) {
        QthTokens(
            scanZone = Palette2027Aqua.night,
            accentWarm = Palette2027Aqua.brand,
            success = Palette2027Aqua.darkSuccess,
            selectedBackground = Palette2027Aqua.darkAccent,
            selectedContent = Palette2027Aqua.darkPrimary,
        )
    } else {
        QthTokens(
            scanZone = Palette2027Aqua.night,
            accentWarm = Palette2027Aqua.brand,
            success = Palette2027Aqua.success,
            selectedBackground = Palette2027Aqua.brandSoft,
            selectedContent = Palette2027Aqua.primary,
        )
    }
    CompositionLocalProvider(LocalQthTokens provides tokens) {
        MaterialTheme(
            colorScheme = if (dark) DarkScheme else LightScheme,
            typography = AppTypography,
            content = content,
        )
    }
}
