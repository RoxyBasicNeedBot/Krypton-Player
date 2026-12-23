package dev.roxy.kryptonplayer.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import dev.roxy.kryptonplayer.core.ui.R

// Authentic JioHotstar Typography Family (Official Inter font extracted directly from Hotstar APK)
val JioHotstarFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_semibold, FontWeight.Bold), // In Hotstar, bold elements map to sleek SemiBold to avoid chunky fat text
)

// App-wide Typography Scale matching JioHotstar's sleek, modern OTT aesthetic
val Typography = Typography(
    displayLarge = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 57.sp,
        lineHeight = 64.sp,
        letterSpacing = (-0.25).sp,
    ),
    displayMedium = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 45.sp,
        lineHeight = 52.sp,
        letterSpacing = 0.sp,
    ),
    displaySmall = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 36.sp,
        lineHeight = 44.sp,
        letterSpacing = 0.sp,
    ),
    headlineLarge = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 32.sp,
        lineHeight = 40.sp,
        letterSpacing = 0.sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 36.sp,
        letterSpacing = 0.sp,
    ),
    headlineSmall = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 32.sp,
        letterSpacing = 0.sp,
    ),
    titleLarge = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = 0.15.sp,
    ),
    titleMedium = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.15.sp,
    ),
    titleSmall = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.25.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.2.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
    ),
    labelLarge = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        letterSpacing = 0.1.sp,
    ),
    labelMedium = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = JioHotstarFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.3.sp,
    ),
)

// System Font Typography Scale matching the exact same metrics with Android's default typeface
val SystemTypography = Typography(
    displayLarge = Typography.displayLarge.copy(fontFamily = FontFamily.Default),
    displayMedium = Typography.displayMedium.copy(fontFamily = FontFamily.Default),
    displaySmall = Typography.displaySmall.copy(fontFamily = FontFamily.Default),
    headlineLarge = Typography.headlineLarge.copy(fontFamily = FontFamily.Default),
    headlineMedium = Typography.headlineMedium.copy(fontFamily = FontFamily.Default),
    headlineSmall = Typography.headlineSmall.copy(fontFamily = FontFamily.Default),
    titleLarge = Typography.titleLarge.copy(fontFamily = FontFamily.Default),
    titleMedium = Typography.titleMedium.copy(fontFamily = FontFamily.Default),
    titleSmall = Typography.titleSmall.copy(fontFamily = FontFamily.Default),
    bodyLarge = Typography.bodyLarge.copy(fontFamily = FontFamily.Default),
    bodyMedium = Typography.bodyMedium.copy(fontFamily = FontFamily.Default),
    bodySmall = Typography.bodySmall.copy(fontFamily = FontFamily.Default),
    labelLarge = Typography.labelLarge.copy(fontFamily = FontFamily.Default),
    labelMedium = Typography.labelMedium.copy(fontFamily = FontFamily.Default),
    labelSmall = Typography.labelSmall.copy(fontFamily = FontFamily.Default),
)
