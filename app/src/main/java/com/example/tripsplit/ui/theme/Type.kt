package com.example.tripsplit.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.example.tripsplit.R

/** Inter (SIL Open Font License, see assets/licenses/inter-OFL.txt), bundled so it works offline. */
@OptIn(ExperimentalTextApi::class)
private fun inter(weight: FontWeight) = Font(
    resId = R.font.inter,
    weight = weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)),
)

val Inter = FontFamily(
    inter(FontWeight.Normal),
    inter(FontWeight.Medium),
    inter(FontWeight.SemiBold),
    inter(FontWeight.Bold),
)

private val Default = Typography()

private fun TextStyle.inter(weight: FontWeight? = null) =
    copy(fontFamily = Inter, fontWeight = weight ?: fontWeight)

val TripSplitTypography = Typography(
    displayLarge = Default.displayLarge.inter(),
    displayMedium = Default.displayMedium.inter(),
    displaySmall = Default.displaySmall.inter(FontWeight.SemiBold).copy(letterSpacing = (-0.5).sp),
    headlineLarge = Default.headlineLarge.inter(FontWeight.SemiBold),
    headlineMedium = Default.headlineMedium.inter(FontWeight.SemiBold),
    headlineSmall = Default.headlineSmall.inter(FontWeight.SemiBold),
    titleLarge = Default.titleLarge.inter(FontWeight.SemiBold),
    titleMedium = Default.titleMedium.inter(FontWeight.Medium),
    titleSmall = Default.titleSmall.inter(FontWeight.Medium),
    bodyLarge = Default.bodyLarge.inter(),
    bodyMedium = Default.bodyMedium.inter(),
    bodySmall = Default.bodySmall.inter(),
    labelLarge = Default.labelLarge.inter(FontWeight.Medium),
    labelMedium = Default.labelMedium.inter(FontWeight.Medium),
    labelSmall = Default.labelSmall.inter(FontWeight.Medium),
)
