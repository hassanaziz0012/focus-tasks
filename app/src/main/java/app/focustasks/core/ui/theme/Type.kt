@file:OptIn(ExperimentalTextApi::class)

package app.focustasks.core.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import app.focustasks.R

private fun bricolage(weight: Int, width: Float = 100f) = Font(
    resId = R.font.bricolage_grotesque,
    weight = FontWeight(weight),
    variationSettings = FontVariation.Settings(FontVariation.weight(weight), FontVariation.width(width)),
)

/** Bricolage Grotesque (OFL) for large text; body and labels use the device font, which suits small sizes and all scripts. */
val DisplayFont: FontFamily = FontFamily(bricolage(400), bricolage(500), bricolage(600), bricolage(700), bricolage(800))

private fun TextStyle.display(weight: Int) = copy(fontFamily = DisplayFont, fontWeight = FontWeight(weight))

internal val AppTypography: Typography = Typography().run {
    copy(
        displayLarge = displayLarge.display(500),
        displayMedium = displayMedium.display(500),
        displaySmall = displaySmall.display(500),
        headlineLarge = headlineLarge.display(500),
        headlineMedium = headlineMedium.display(500),
        headlineSmall = headlineSmall.display(500),
        titleLarge = titleLarge.display(500),
        displayLargeEmphasized = displayLargeEmphasized.display(800),
        displayMediumEmphasized = displayMediumEmphasized.display(800),
        displaySmallEmphasized = displaySmallEmphasized.display(800),
        headlineLargeEmphasized = headlineLargeEmphasized.display(700),
        headlineMediumEmphasized = headlineMediumEmphasized.display(700),
        headlineSmallEmphasized = headlineSmallEmphasized.display(700),
        titleLargeEmphasized = titleLargeEmphasized.display(700),
    )
}

/** Digits of equal width, for anything that counts or lines up in columns. */
fun TextStyle.tabularDigits(): TextStyle = copy(fontFeatureSettings = "tnum")
