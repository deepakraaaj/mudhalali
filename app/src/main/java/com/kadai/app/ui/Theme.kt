package com.kadai.app.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.kadai.app.R

object Ink {
    val dark = Color(0xFF14201F)
    val soft = Color(0xFF55625F)
    val line = Color(0xFFDDE4E1)
    val wall = Color(0xFFF1F5F3)
    val field = Color(0xFFE9EFEC)
    val paper = Color.White

    /** Peacock green: what can be tapped, what is chosen, and the head of a tab. */
    val brand = Color(0xFF0B5B57)
    /** A light wash of it, for second choices. */
    val brandSoft = Color(0xFFDCECE8)
    /** The palest wash of it, for goods to stand on. */
    val ground = Color(0xFFEAF2EF)

    /** Dots and fills. */
    val green = Color(0xFF57B583)
    val amber = Color(0xFFE39A2D)
    val red = Color(0xFFE5484D)

    /** The same three, dark enough to read as text on white. */
    val greenText = Color(0xFF1F7A4D)
    val amberText = Color(0xFF96590A)
    val redText = Color(0xFFB4262C)

    /** Behind item photos, which are taken on white. */
    val wallBrush = Brush.verticalGradient(listOf(Color.White, Color.White))
}

@OptIn(ExperimentalTextApi::class)
private fun anek(weight: FontWeight, width: Float) = Font(
    R.font.anek_tamil, weight,
    variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight), FontVariation.width(width)),
)

private val weights = listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold)

/** One family for Tamil and English. */
val Anek = FontFamily(weights.map { anek(it, 100f) })

/** Narrow figures for price tags. */
val AnekNarrow = FontFamily(weights.map { anek(it, 80f) })

private fun style(size: Int, weight: FontWeight, line: Int) =
    TextStyle(fontFamily = Anek, fontSize = size.sp, fontWeight = weight, lineHeight = line.sp, color = Ink.dark)

/** Big prices and totals. */
fun priceStyle(size: TextUnit, color: Color = Ink.dark) = TextStyle(
    fontFamily = AnekNarrow, fontSize = size, lineHeight = size, fontWeight = FontWeight.SemiBold, color = color,
    fontFeatureSettings = "tnum",
)

private val type = Typography(
    headlineMedium = style(28, FontWeight.SemiBold, 34),
    headlineSmall = style(24, FontWeight.SemiBold, 30),
    titleLarge = style(21, FontWeight.SemiBold, 27),
    titleMedium = style(18, FontWeight.SemiBold, 24),
    titleSmall = style(16, FontWeight.SemiBold, 22),
    bodyLarge = style(18, FontWeight.Normal, 25),
    bodyMedium = style(16, FontWeight.Normal, 23),
    bodySmall = style(14, FontWeight.Normal, 20),
    labelLarge = style(18, FontWeight.SemiBold, 24),
    labelMedium = style(14, FontWeight.Medium, 18),
    labelSmall = style(13, FontWeight.Medium, 16),
)

@Composable
fun KadaiTheme(content: @Composable () -> Unit) = MaterialTheme(
    colorScheme = lightColorScheme(
        primary = Ink.brand, onPrimary = Color.White, secondary = Ink.soft, onSecondary = Color.White,
        background = Ink.wall, onBackground = Ink.dark, surface = Ink.paper, onSurface = Ink.dark,
        surfaceVariant = Ink.field, onSurfaceVariant = Ink.soft, outline = Ink.line, error = Ink.redText,
        surfaceContainerLow = Ink.paper, surfaceContainer = Ink.paper, surfaceContainerHigh = Ink.paper,
        secondaryContainer = Ink.field, onSecondaryContainer = Ink.dark,
    ),
    typography = type,
    content = content,
)
