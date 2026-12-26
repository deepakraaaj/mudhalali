package com.kadai.app.feature.setup

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.PackShape
import com.kadai.app.ui.Ink
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Pose

/** [photo] is a photo that ships with the app; [shape] stands in when there is none. */
data class ShownPack(val shape: PackShape, val photo: String = "")

/** Goods on the counter under the shop's name. Two photos, 1080 x 760: packs behind, bowls in front. */
@Composable
fun ShopFront(name: String, modifier: Modifier = Modifier, faded: Boolean = false, pose: Pose = Pose.VANAKKAM) = BoxWithConstraints(modifier.fillMaxWidth().background(Ink.brand).clipToBounds()) {
    // When the keyboard takes the room, the counter hides the lower part of the goods and the name stays.
    val goods = minOf(maxWidth * 760f / 1080f, (maxHeight - 104.dp).coerceAtLeast(0.dp))
    // He steps back when the keyboard leaves no room.
    val room = maxHeight - goods - 104.dp
    Column {
        if (room >= 96.dp) Mudhalali(pose, Modifier.padding(top = 14.dp).align(Alignment.CenterHorizontally), minOf(room - 14.dp, 168.dp))
        ShopSign(name, Modifier.weight(1f), faded)
        Box(Modifier.fillMaxWidth().height(goods)) {
            Goods(R.drawable.setup_goods_back, 0)
            Goods(R.drawable.setup_goods_front, 120)
        }
    }
}

@Composable
private fun Goods(picture: Int, wait: Int) {
    var arrived by rememberSaveable { mutableStateOf(false) }
    val come = remember { Animatable(if (arrived) 1f else 0f) }
    LaunchedEffect(Unit) { come.animateTo(1f, tween(300, wait, LinearOutSlowInEasing)); arrived = true }
    Image(
        painterResource(picture), null, Modifier.fillMaxSize().graphicsLayer { translationY = (1 - come.value) * 56.dp.toPx(); alpha = come.value },
        Alignment.TopCenter, ContentScale.Crop,
    )
}

/** The board above the shop. [faded] while it only shows what will go there. */
@Composable
fun ShopSign(name: String, modifier: Modifier = Modifier, faded: Boolean = false) = Box(modifier.fillMaxWidth().background(Ink.brand).heightIn(min = 104.dp).padding(horizontal = 20.dp, vertical = 10.dp), Alignment.Center) {
    // A long name takes smaller letters, so all of it fits on the board.
    val (letters, line) = if (name.length > 34) 21.sp to 27.sp else if (name.length > 14) 28.sp to 36.sp else 34.sp to 42.sp
    Text(name, style = MaterialTheme.typography.headlineMedium.copy(fontSize = letters, lineHeight = line), color = if (faded) Color.White.copy(alpha = .6f) else Color.White, textAlign = TextAlign.Center, maxLines = 3, overflow = TextOverflow.Ellipsis)
}

/** One white block on the pale wall. */
@Composable
internal fun Block(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.padding(horizontal = 14.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Ink.paper), content = content)

/** The buttons at the foot of a screen. */
@Composable
internal fun Foot(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally, content)

/** A sign on a round patch, for screens with no photo of their own. */
@Composable
internal fun RoundIcon(icon: ImageVector, modifier: Modifier = Modifier, ink: Color = Ink.brand, back: Color = Ink.brandSoft) =
    Box(modifier.size(76.dp).background(back, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(38.dp), ink) }

/** A field with no outline until it is being typed in. */
@Composable
internal fun fieldColors(back: Color) = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = back, unfocusedContainerColor = back, focusedBorderColor = Ink.brand, unfocusedBorderColor = Color.Transparent,
)
