package com.kadai.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import java.io.File

/** Pack outlines on a 200 x 200 board, standing on y = 190. */
private val outlines: Map<PackShape, Path> = mapOf(
    PackShape.BAG to "M42 22h116l-5 12c10 50 10 96 0 148l5 8H42l5-8c-10-52-10-98 0-148z",
    PackShape.BOX to "M46 34h108v156H46z",
    PackShape.JAR to "M50 52c0-6 5-10 11-10h78c6 0 11 4 11 10v126c0 7-5 12-12 12H62c-7 0-12-5-12-12z",
    PackShape.BOTTLE to "M84 34h32v18c2 16 30 20 30 46v80c0 7-5 12-12 12H66c-7 0-12-5-12-12V98c0-26 28-30 30-46z",
    PackShape.SARAM to "M66 6h68v184H66z",
    PackShape.SACK to "M34 92c-6-14 6-24 18-18c30-10 66-10 96 0c12-6 24 4 18 18c10 34 8 68-4 98H38c-12-30-14-64-4-98z",
    PackShape.TIN to "M44 44h112v146H44z",
    PackShape.TRAY to "M22 130h156l-12 60H34z",
).mapValues { PathParser().parsePathString(it.value).toPath() }


/** A photo that ships with the app, on white. */
@Composable
fun Photo(name: String, modifier: Modifier = Modifier) =
    AsyncImage("file:///android_asset/photos/$name.webp", null, modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Fit)

/** The item's photo, or a plain sign of how it is packed when there is none yet. */
@Composable
fun PackArt(product: Product, modifier: Modifier = Modifier) {
    if (product.photoPath != null) AsyncImage(File(product.photoPath), null, modifier.clip(RoundedCornerShape(12.dp)), contentScale = ContentScale.Crop)
    else if (product.picture.isNotEmpty()) Photo(product.picture, modifier)
    else PackSign(product.shape, modifier)
}

/** A flat outline of a pack: bag, box, jar, saram and so on. */
@Composable
fun PackSign(shape: PackShape, modifier: Modifier = Modifier) = Box(
    modifier.clip(RoundedCornerShape(12.dp)).background(Ink.brandSoft).drawWithCache {
        val scale = minOf(size.width, size.height) * .62f / 200f
        val dx = (size.width - 200f * scale) / 2
        val dy = (size.height - 200f * scale) / 2
        val outline = Path().apply { addPath(outlines.getValue(shape)); transform(Matrix().apply { translate(dx, dy); scale(scale, scale) }) }
        val pen = Stroke(9f * scale, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) = Offset(dx + x1 * scale, dy + y1 * scale) to Offset(dx + x2 * scale, dy + y2 * scale)
        val marks = when (shape) {
            PackShape.SARAM -> listOf(line(66f, 52f, 134f, 52f), line(66f, 98f, 134f, 98f), line(66f, 144f, 134f, 144f))
            PackShape.BAG -> listOf(line(54f, 44f, 146f, 44f))
            PackShape.BOX -> listOf(line(46f, 72f, 154f, 72f))
            PackShape.JAR -> listOf(line(56f, 22f, 144f, 22f))
            PackShape.BOTTLE -> listOf(line(84f, 16f, 116f, 16f))
            PackShape.TIN -> listOf(line(84f, 26f, 116f, 26f))
            PackShape.SACK -> listOf(line(62f, 118f, 138f, 118f))
            PackShape.TRAY -> emptyList()
        }
        onDrawBehind {
            if (shape == PackShape.TRAY) for (i in 0..3) drawOval(Ink.brand, Offset(dx + (32f + i * 35f) * scale, dy + 78f * scale), Size(31f * scale, 46f * scale), style = pen)
            drawPath(outline, Color.White)
            drawPath(outline, Ink.brand, style = pen)
            for ((from, to) in marks) drawLine(Ink.brand, from, to, pen.width, StrokeCap.Round)
        }
    },
)
