package com.kadai.app.feature.brain

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kadai.app.KadaiApp
import com.kadai.app.data.Product
import com.kadai.app.ui.Go
import com.kadai.app.ui.Ink
import com.kadai.app.ui.names
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

fun NavGraphBuilder.brainScreens(nav: NavController) {
    composable(Go.TODAY) { TodayScreen(nav) }
    composable(Go.OFFER) { OfferScreen(nav, it.arguments?.getString("id")?.toLongOrNull() ?: 0) }
    composable(Go.SALESMAN) { SalesmanScreen(nav, it.arguments?.getString("id")?.toLongOrNull() ?: 0) }
    composable(Go.FESTIVALS) { FestivalsScreen(nav) }
}

/** Saves even when the screen closes at once. [onError] tells the owner it did not work. */
internal fun KadaiApp.write(onError: () -> Unit, block: suspend () -> Unit) {
    scope.launch {
        try { block() } catch (e: CancellationException) { throw e } catch (_: Exception) { onError() }
    }
}

internal val appLocale: Locale
    @Composable @ReadOnlyComposable get() = LocalConfiguration.current.locales[0]

/** Name in the language on screen, with the size. */
@Composable @ReadOnlyComposable
internal fun Product.title(): String = title(appLocale.language)

internal fun Product.title(language: String) = listOf(names(language).first, sizeLabel).filter { it.isNotBlank() }.joinToString(" ")

internal fun dateWords(day: Long, locale: Locale, pattern: String = "d MMMM"): String =
    LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern(pattern, locale))

/** A piece of a white block with round corners, for lists drawn row by row. */
internal fun Modifier.slab(first: Boolean = true, last: Boolean = true): Modifier {
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    return padding(horizontal = 12.dp).clip(RoundedCornerShape(top, top, bottom, bottom))
}

/** The thin line between two rows of a white block. */
@Composable
internal fun RowLine() = Box(Modifier.padding(horizontal = 12.dp).fillMaxWidth().background(Ink.paper).padding(start = 18.dp).height(1.dp).background(Ink.line))

internal val Product.hasPhoto get() = photoPath != null || picture.isNotEmpty()

/** A person or a job where a photo of goods would stand. */
@Composable
internal fun RoundSign(icon: ImageVector, size: Dp) =
    Box(Modifier.size(size).background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(size * .54f), Ink.brand) }

@Composable
internal fun Heading(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
    style = MaterialTheme.typography.titleMedium, color = Ink.soft,
)
