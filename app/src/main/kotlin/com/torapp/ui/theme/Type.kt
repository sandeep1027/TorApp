package com.torapp.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val TorAppTypography = Typography(
    // Screen titles.
    displaySmall = style(FontWeight.Bold, 28, 34, -0.25),
    headlineLarge = style(FontWeight.Bold, 28, 34, -0.25),
    headlineMedium = style(FontWeight.Bold, 28, 34, -0.25),
    // Headings and the titles of cards and dialogs.
    headlineSmall = style(FontWeight.SemiBold, 16, 22),
    titleLarge = style(FontWeight.SemiBold, 16, 22),
    titleMedium = style(FontWeight.SemiBold, 16, 22),
    // Body text, and smaller titles.
    titleSmall = style(FontWeight.SemiBold, 14, 20),
    bodyLarge = style(FontWeight.Normal, 16, 24),
    bodyMedium = style(FontWeight.Normal, 14, 20),
    labelLarge = style(FontWeight.SemiBold, 14, 20, 0.1),
    // Details, counts and captions.
    bodySmall = style(FontWeight.Normal, 12, 16),
    labelMedium = style(FontWeight.SemiBold, 12, 16, 0.4),
    labelSmall = style(FontWeight.Normal, 12, 16, 0.4),
)

private fun style(weight: FontWeight, size: Int, line: Int, spacing: Double = 0.0) = TextStyle(
    fontFamily = FontFamily.SansSerif,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = spacing.sp,
)

val TorAppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(32.dp),
)
