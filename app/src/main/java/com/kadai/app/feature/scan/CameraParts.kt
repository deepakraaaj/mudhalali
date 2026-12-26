package com.kadai.app.feature.scan

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.NoPhotography
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kadai.app.R
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink

/** Back on the left; 2x and torch on the right when the phone has them. */
@Composable
fun CameraTools(lens: Lens, onBack: () -> Unit, onNear: () -> Unit, onLight: () -> Unit, modifier: Modifier = Modifier) = Row(
    modifier.fillMaxWidth().padding(12.dp), Arrangement.spacedBy(12.dp),
) {
    Tool(stringResource(R.string.back), false, onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, null, Modifier.size(26.dp)) }
    Spacer(Modifier.weight(1f))
    if (lens.near != null) Tool(stringResource(R.string.scan_near), lens.near, onNear) {
        Text(if (lens.near) "2x" else "1x", style = MaterialTheme.typography.titleMedium, color = androidx.compose.material3.LocalContentColor.current)
    }
    if (lens.light != null) Tool(stringResource(if (lens.light) R.string.scan_light_off else R.string.scan_light_on), lens.light, onLight) {
        Icon(if (lens.light) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff, null, Modifier.size(26.dp))
    }
}

@Composable
private fun Tool(label: String, on: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) = Surface(
    onClick, Modifier.size(52.dp).semantics { contentDescription = label }, shape = CircleShape,
    color = if (on) Color.White else Color.Black.copy(alpha = .5f), contentColor = if (on) Ink.dark else Color.White,
) { Box(contentAlignment = Alignment.Center) { content() } }

/** Four corners showing where to hold the pack, and one line saying what to show. */
@Composable
fun AimFrame(hint: String, width: Dp, height: Dp, modifier: Modifier = Modifier) = Column(modifier, Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally) {
    Text(
        hint, Modifier.background(Color.Black.copy(alpha = .55f), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.titleSmall, color = Color.White, textAlign = TextAlign.Center,
    )
    Canvas(Modifier.size(width, height)) {
        val arm = 26.dp.toPx()
        for (x in listOf(0f, size.width)) for (y in listOf(0f, size.height)) {
            val dx = if (x == 0f) arm else -arm
            val dy = if (y == 0f) arm else -arm
            drawLine(Color.White, Offset(x, y), Offset(x + dx, y), 4.dp.toPx(), StrokeCap.Round)
            drawLine(Color.White, Offset(x, y), Offset(x, y + dy), 4.dp.toPx(), StrokeCap.Round)
        }
    }
}

/** In place of the picture: what is wrong and the one thing that fixes it. [why] says what the camera is for. */
@Composable
fun TroubleCard(trouble: Trouble, why: String, onFix: () -> Unit, modifier: Modifier = Modifier) = Column(
    modifier.padding(horizontal = 24.dp).fillMaxWidth().background(Ink.paper, RoundedCornerShape(20.dp)).padding(20.dp),
    Arrangement.spacedBy(14.dp), Alignment.CenterHorizontally,
) {
    Box(Modifier.size(72.dp).background(Ink.brandSoft, CircleShape), Alignment.Center) {
        Icon(if (trouble == Trouble.ASK) Icons.Rounded.PhotoCamera else Icons.Rounded.NoPhotography, null, Modifier.size(36.dp), Ink.brand)
    }
    Text(
        when (trouble) { Trouble.ASK -> why; Trouble.BLOCKED -> stringResource(R.string.scan_blocked); Trouble.BROKEN -> stringResource(R.string.scan_broken) },
        style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center,
    )
    when (trouble) {
        Trouble.ASK -> BigButton(stringResource(R.string.scan_allow), onFix)
        Trouble.BLOCKED -> BigButton(stringResource(R.string.scan_settings), onFix, icon = Icons.Rounded.Settings)
        Trouble.BROKEN -> Unit
    }
}

/** White paper rising from the bottom edge, over the picture. */
@Composable
fun BottomPaper(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Surface(
    modifier.fillMaxWidth(), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp), Ink.paper, Ink.dark,
) { Column(Modifier.padding(16.dp), Arrangement.spacedBy(12.dp), content = content) }
