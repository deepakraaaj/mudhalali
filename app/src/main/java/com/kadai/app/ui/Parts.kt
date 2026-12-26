package com.kadai.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.domain.rupees

/** A plain screen: back arrow, title, content. Insets are already handled. */
@Composable
fun Page(title: String, onBack: (() -> Unit)?, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) {
                IconButton(onBack, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back)) }
            } else Spacer(Modifier.width(12.dp))
            Text(title, Modifier.weight(1f).padding(horizontal = 4.dp), style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            actions()
        }
        content()
    }
}

/** The dark top of a tab. Words and icons inside are white. */
@Composable
fun Head(title: String, modifier: Modifier = Modifier, actions: @Composable RowScope.() -> Unit = {}, content: @Composable ColumnScope.() -> Unit = {}) =
    Surface(modifier.fillMaxWidth(), color = Ink.brand, contentColor = Color.White) {
        Column {
            Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 18.dp, end = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                actions()
            }
            content()
        }
    }

/** The one main action on a screen. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true, color: Color = Ink.brand) =
    PressButton(onClick, modifier.fillMaxWidth(), enabled, color, Color.White, null, 60.dp) { ButtonWords(text, icon) }

/** A second choice beside or under the main one. */
@Composable
fun LineButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) =
    PressButton(onClick, modifier, enabled, Ink.brandSoft, Ink.brand, null, 54.dp) { ButtonWords(text, icon) }

@Composable
private fun PressButton(onClick: () -> Unit, modifier: Modifier, enabled: Boolean, color: Color, ink: Color, border: BorderStroke?, height: Dp, content: @Composable () -> Unit) {
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) .97f else 1f, tween(90), label = "press")
    Surface(
        onClick, modifier.heightIn(min = height).graphicsLayer { scaleX = scale; scaleY = scale; alpha = if (enabled) 1f else .35f },
        enabled = enabled, shape = RoundedCornerShape(14.dp), color = color, contentColor = ink, border = border, interactionSource = touch,
    ) { Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), Alignment.Center) { content() } }
}

@Composable
private fun ButtonWords(text: String, icon: ImageVector?) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
    if (icon != null) Icon(icon, null, Modifier.size(24.dp))
    Text(text, style = MaterialTheme.typography.labelLarge, color = androidx.compose.material3.LocalContentColor.current, textAlign = TextAlign.Center)
}

/** One of a few choices: a filter, a size, cash or UPI. */
@Composable
fun Choice(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, dot: Color? = null, icon: ImageVector? = null) = Surface(
    selected = selected, onClick = onClick, modifier = modifier.heightIn(min = 44.dp), shape = RoundedCornerShape(10.dp),
    color = if (selected) Ink.brand else Ink.paper, contentColor = if (selected) Color.White else Ink.dark,
    border = if (selected) null else BorderStroke(1.dp, Ink.line),
) {
    Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
        if (dot != null) Dot(dot)
        if (icon != null) Icon(icon, null, Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.titleSmall, color = androidx.compose.material3.LocalContentColor.current, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun Dot(color: Color, size: Dp = 12.dp) = Box(Modifier.size(size).background(color, CircleShape))

/** The line under a photo. */
@Composable
fun ShelfEdge(modifier: Modifier = Modifier, height: Dp = 1.dp) = Box(modifier.fillMaxWidth().height(height).background(Ink.line))

/** A price. Shows a dash when it is not set. */
@Composable
fun PriceTag(paise: Long, modifier: Modifier = Modifier, size: TextUnit = 22.sp) =
    Text(if (paise > 0) paise.rupees() else "₹ –", modifier, style = priceStyle(size), maxLines = 1)

/** A white row on the grey wall, for lists. */
@Composable
fun PaperRow(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().background(Ink.paper).then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
        .heightIn(min = 64.dp).padding(horizontal = 18.dp, vertical = 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically, content,
)

/** Shown when a list has nothing: say what to do next, with a button when there is one. */
@Composable
fun Empty(text: String, modifier: Modifier = Modifier, pose: Pose = Pose.ILLA, action: String? = null, onAction: () -> Unit = {}) = Column(
    modifier.fillMaxWidth().padding(36.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally,
) {
    Mudhalali(pose)
    Text(text, style = MaterialTheme.typography.bodyLarge, color = Ink.soft, textAlign = TextAlign.Center)
    if (action != null) LineButton(action, onAction)
}

/** Large number keys, so amounts never need the phone keyboard. [text] is what was typed so far. */
@Composable
fun KeyPad(text: String, onText: (String) -> Unit, modifier: Modifier = Modifier, decimals: Int = 2, maxDigits: Int = 7, keepZeros: Boolean = false) {
    fun press(key: String) {
        val next = when {
            key == "<" -> text.dropLast(1)
            key == "." -> if (decimals == 0 || '.' in text) text else text.ifEmpty { "0" } + "."
            '.' in text && text.substringAfter('.').length >= decimals -> text
            '.' !in text && text.length >= maxDigits -> text
            text == "0" && !keepZeros -> key
            else -> text + key
        }
        if (next != text) onText(next)
    }
    val eraseLabel = stringResource(R.string.delete)
    Column(modifier, Arrangement.spacedBy(6.dp)) {
        for (row in listOf("123", "456", "789", ".0<")) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in row) {
                val key = c.toString()
                val hidden = key == "." && decimals == 0
                Box(
                    Modifier.weight(1f).height(56.dp).background(if (hidden) Color.Transparent else Ink.field, RoundedCornerShape(12.dp))
                        .then(if (hidden) Modifier else Modifier.clickable(role = Role.Button) { press(key) })
                        .then(if (key == "<") Modifier.semantics { contentDescription = eraseLabel } else Modifier),
                    Alignment.Center,
                ) {
                    if (key == "<") Icon(Icons.AutoMirrored.Rounded.Backspace, null)
                    else if (!hidden) Text(key, fontSize = 27.sp, fontWeight = FontWeight.SemiBold, fontFamily = Anek)
                }
            }
        }
    }
}
