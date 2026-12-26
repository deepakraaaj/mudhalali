package com.kadai.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.progressSemantics
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/** What the shop owner from the logo is doing. */
enum class Pose {
    /** Palms together: a greeting. */ VANAKKAM,
    /** Well done. */ THUMB,
    /** Down, at the buttons below him. */ POINT,
    THINK, LISTEN,
    /** In the credit notebook. */ WRITE,
    /** Open hands: there is none. */ ILLA,
    /** Twirling his moustache, proud. */ MEESAI,
}

/** The shop owner from the logo, on the logo's yellow. He makes his gesture once when he appears and again when tapped, then stands still. */
@Composable
fun Mudhalali(pose: Pose, modifier: Modifier = Modifier, size: Dp = 132.dp) {
    val time = remember(pose) { Animatable(0f) }
    val scope = rememberCoroutineScope()
    suspend fun move() { time.snapTo(0f); time.animateTo(1f, tween(1_900, easing = LinearEasing)) }
    LaunchedEffect(pose) { move() }
    val disc = remember { Path().apply { addOval(Rect(Offset(540f, 540f), 540f)) } }
    Canvas(modifier.size(size).pointerInput(pose) { detectTapGestures { scope.launch { move() } } }) {
        val t = time.value
        val swing = sin(t * 6 * PI.toFloat()) * (1 - t)
        scale(this.size.width / 1080f, Offset.Zero) {
            drawCircle(Yellow, 540f, Offset(540f, 540f))
            clipPath(disc) {
                withTransform({ translate(0f, -92f); scale(1.12f, 1.12f, Offset(540f, 640f)) }) { figure(pose, swing, blink = t in .55f.. .62f) }
            }
        }
    }
}

/** He is at work: line after line in his notebook, a page turned, and on. Shown while something takes a while. */
@Composable
fun MudhalaliBusy(modifier: Modifier = Modifier, size: Dp = 144.dp) {
    val loop = rememberInfiniteTransition(label = "busy")
    val page by loop.animateFloat(0f, 1f, infiniteRepeatable(tween(3_200, easing = LinearEasing)), label = "page")
    val ring by loop.animateFloat(0f, 360f, infiniteRepeatable(tween(1_400, easing = LinearEasing)), label = "ring")
    val disc = remember { Path().apply { addOval(Rect(Offset(540f, 540f), 540f)) } }
    Canvas(modifier.size(size).progressSemantics()) {
        scale(this.size.width / 1240f, Offset.Zero) {
            drawCircle(Ink.line, 600f, Offset(620f, 620f), style = Stroke(26f))
            drawArc(Ink.brand, ring - 90f, 96f, false, Offset(20f, 20f), Size(1200f, 1200f), style = Stroke(26f, cap = StrokeCap.Round))
            translate(80f, 80f) {
                drawCircle(Yellow, 540f, Offset(540f, 540f))
                clipPath(disc) {
                    withTransform({ translate(0f, -92f); scale(1.12f, 1.12f, Offset(540f, 640f)) }) { figure(Pose.WRITE, sin(page * 2 * PI.toFloat()) * .5f, blink = page in .84f.. .89f, page = page) }
                }
            }
        }
    }
}

private val Yellow = Color(0xFFFFC91F)
private val Skin = Color(0xFFC67B45)
private val Shade = Color(0xFFAD6533)
private val Hair = Color(0xFF2B1B17)
private val Fold = Color(0xFFDDE6EA)
private val Red = Color(0xFFE5303A)

private val paths = HashMap<String, Path>()
private fun path(d: String) = paths.getOrPut(d) { PathParser().parsePathString(d).toPath() }
private fun DrawScope.fill(d: String, color: Color) = drawPath(path(d), color)
private fun DrawScope.line(d: String, color: Color, width: Float) = drawPath(path(d), color, style = Stroke(width, cap = StrokeCap.Round, join = StrokeJoin.Round))
private fun DrawScope.box(x: Float, y: Float, w: Float, h: Float, round: Float, color: Color) = drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(round))

/** Drawn with the origin at the middle of the palm, fingers up. [flip] is -1 for the mirrored hand. */
private fun DrawScope.hand(x: Float, y: Float, turn: Float, flip: Float = 1f, big: Float = 1f, draw: DrawScope.() -> Unit) =
    withTransform({ translate(x, y); rotate(turn, Offset.Zero); scale(flip * big, big, Offset.Zero) }) { draw() }

/** Fingers and a palm as one shape with one outline. */
private fun DrawScope.skin(palm: String?, vararg fingers: Pair<String, Float>) {
    for ((d, w) in fingers) line(d, Shade, w + 12)
    if (palm != null) line(palm, Shade, 12f)
    for ((d, w) in fingers) line(d, Skin, w)
    if (palm != null) fill(palm, Skin)
}

private const val PALM = "M-46 -20Q-46 -44 -20 -44H20Q46 -44 46 -20V20Q46 58 0 58Q-46 58 -46 20Z"
private const val FIST = "M-54 -26Q-54 -52 -28 -52H26Q52 -52 52 -26V26Q52 52 26 52H-28Q-54 52 -54 26Z"
private const val PINCH = "M30 -34Q46 -30 60 0Q60 50 20 52Q-6 50 0 10Z"

private fun DrawScope.open() = skin(PALM, "M-34 -28L-50 -104" to 27f, "M-12 -34L-17 -126" to 28f, "M13 -34L19 -122" to 28f, "M35 -26L52 -96" to 26f, "M38 26L84 -16" to 30f)
private fun DrawScope.cupped() {
    skin(PALM, "M-28 -30L-26 -110" to 27f, "M-8 -34L-6 -124" to 28f, "M13 -34L14 -118" to 28f, "M32 -26L34 -98" to 25f, "M-36 24L-84 -22" to 30f)
    line("M-17 -36V-66M4 -38V-70M24 -36V-64", Shade, 6f)
}
private fun DrawScope.thumb() { skin(FIST, "M-22 -30L-14 -112" to 40f); line("M2 -26H46M-2 0H48M2 26H44", Shade, 8f) }
private fun DrawScope.finger() { skin(FIST, "M-30 -30V-138" to 32f); line("M-4 -48V-14M20 -48V-14", Shade, 8f); skin(null, "M-40 22L6 6" to 30f) }
private fun DrawScope.grip() { skin(FIST); line("M-10 -26H46M-14 0H48M-10 26H44", Shade, 8f); skin(null, "M-34 -8L8 -34" to 30f) }

private fun DrawScope.pencil() {
    box(-20f, -130f, 40f, 220f, 0f, Red)
    fill("M-20 -130L0 -178L20 -130Z", Color(0xFFFFE3B8)); fill("M-7 -161L0 -178L7 -161Z", Hair)
    box(-20f, 70f, 40f, 26f, 8f, Color.White)
}

/** From the shoulder over the elbow to the wrist. The forearm and what it [holds] turn about the elbow by [turn] degrees. [inFront] when the forearm crosses the body. */
private fun DrawScope.arm(left: Boolean, elbow: Offset, wrist: Offset, turn: Float = 0f, inFront: Boolean = false, holds: DrawScope.() -> Unit = {}) {
    val shoulder = Offset(if (left) 310f else 770f, 900f)
    fun limb(a: Offset, b: Offset, color: Color, w: Float) = drawLine(color, a, b, w, StrokeCap.Round)
    fun forearm() = rotate(turn, elbow) { limb(elbow, wrist, Shade, 86f); limb(elbow, wrist, Skin, 74f) }
    if (!inFront) forearm()
    limb(shoulder, elbow, Fold, 142f); limb(shoulder, elbow, Color.White, 130f)
    drawCircle(Color.White, 74f, shoulder)
    if (inFront) forearm()
    rotate(turn, elbow, holds)
}

private fun DrawScope.shirt() {
    fill("M150 1500V1080Q170 850 420 822H660Q910 850 930 1080V1500Z", Color.White)
    fill("M440 800H640V850L540 930L440 850Z", Shade)
    fill("M440 822L540 930L450 985L392 838Z M640 822L540 930L630 985L688 838Z", Fold)
    line("M540 940V1400", Fold, 8f)
}

private enum class Mouth { SMILE, LAUGH, FLAT }

/** The same face as the logo. [look] moves the pupils. */
private fun DrawScope.head(closed: Boolean, look: Offset = Offset.Zero, brows: String = "M376 474Q440 440 506 476M574 476Q640 440 704 474", mouth: Mouth = Mouth.SMILE, pencil: Boolean = true) {
    drawCircle(Shade, 56f, Offset(300f, 580f)); drawCircle(Shade, 56f, Offset(780f, 580f))
    box(306f, 300f, 468f, 560f, 222f, Skin)
    fill("M290 540C262 330 380 232 560 232C730 232 812 340 790 540C772 520 764 470 752 440C640 446 500 424 440 366C420 430 340 440 326 470C314 496 306 520 290 540Z", Hair)
    if (pencil) withTransform({ translate(790f, 470f); rotate(-24f, Offset.Zero) }) { pencil() }
    if (closed) line("M396 580Q446 520 496 580M584 580Q634 520 684 580", Hair, 24f)
    else for ((x, inward) in listOf(446f to 8f, 634f to -8f)) {
        drawOval(Color.White, Offset(x - 62, 490.6f), Size(124f, 138.8f))
        drawCircle(Hair, 34.7f, Offset(x + inward, 564f) + look)
        drawCircle(Color.White, 11.8f, Offset(x + inward + 12, 546f) + look)
    }
    line(brows, Hair, 26f)
    drawOval(Shade, Offset(496f, 608f), Size(88f, 68f))
    when (mouth) {
        Mouth.SMILE -> fill("M470 742Q540 810 610 742Z", Color.White)
        Mouth.LAUGH -> { fill("M452 742Q540 850 628 742Z", Color(0xFF7A2B22)); fill("M462 744H618Q610 764 540 764Q470 764 462 744Z", Color.White) }
        Mouth.FLAT -> line("M500 786Q540 774 580 786", Hair, 14f)
    }
    translate(540f, 712f) { fill("M0 -22C-30 -58 -92 -52 -118 -14C-134 8 -158 10 -176 -6C-170 46 -118 66 -72 56C-36 50 -10 34 0 14C10 34 36 50 72 56C118 66 170 46 176 -6C158 10 134 8 118 -14C92 -52 30 -58 0 -22Z", Hair) }
}

private const val LINES = 3
/** The part of the loop spent writing. The rest turns the page. */
private const val WRITING = .78f
private fun lineY(i: Int) = -34f + 36f * i

/** Lines of writing from [x], as many as [written]: 1.5 is one line and half of the next. */
private fun DrawScope.lines(x: Float, written: Float) {
    for (i in 0 until LINES) {
        val done = strokeOf(written - i)
        if (done > 0f) drawLine(Color(0xFF7F949C), Offset(x, lineY(i)), Offset(x + 86f * done, lineY(i)), 9f, StrokeCap.Round)
    }
}

/** A line is written in the first four fifths of its time; then the hand goes back for the next one. */
private fun strokeOf(part: Float) = FastOutSlowInEasing.transform((part / .8f).coerceIn(0f, 1f))

/** Where the pencil touches the book, by the same clock as [lines]. */
private fun penAt(page: Float): Offset {
    val end = Offset(106f, lineY(LINES - 1)); val start = Offset(20f, lineY(0))
    if (page >= WRITING) {
        val t = (page - WRITING) / (1 - WRITING)
        val lift = sin(t * PI.toFloat())
        return lerp(end, start, FastOutSlowInEasing.transform(t)) + Offset(60f * lift, 10f * lift)
    }
    val at = page / WRITING * LINES
    val i = at.toInt().coerceAtMost(LINES - 1); val part = at - i
    val from = Offset(20f, lineY(i))
    if (part <= .8f || i == LINES - 1) return from + Offset(86f * strokeOf(part), 0f)
    return lerp(from + Offset(86f, 0f), Offset(20f, lineY(i + 1)), FastOutSlowInEasing.transform((part - .8f) / .2f))
}

private const val ONE_UP = "M376 462Q440 420 506 462M574 480Q640 452 704 488"
private const val SORRY = "M376 490Q440 434 506 460M574 460Q640 434 704 490"

private fun DrawScope.figure(pose: Pose, swing: Float, blink: Boolean, page: Float = .5f) {
    val pen = penAt(page)
    val bow = if (pose == Pose.VANAKKAM) abs(swing) * 34f else 0f
    // A hand that touches the face needs the head to stay where it is.
    val nod = if (pose == Pose.THINK || pose == Pose.MEESAI) 0f else swing * 2.5f
    withTransform({ translate(0f, -130f); scale(.74f, .74f, Offset(540f, 1080f)) }) {
        shirt()
        withTransform({ translate(0f, bow); rotate(nod, Offset(540f, 860f)) }) {
            when (pose) {
                Pose.VANAKKAM -> head(true)
                Pose.THUMB -> head(blink, mouth = Mouth.LAUGH)
                Pose.POINT -> head(blink, Offset(0f, 16f))
                Pose.THINK -> head(blink, Offset(14f, -22f), ONE_UP, Mouth.FLAT)
                Pose.LISTEN -> head(blink, Offset(18f, -4f), ONE_UP)
                Pose.WRITE -> head(blink, Offset((pen.x - 63f) * .16f, 20f + pen.y * .08f), pencil = false)
                Pose.ILLA -> head(blink, Offset(0f, -6f), SORRY, Mouth.FLAT)
                Pose.MEESAI -> head(blink, Offset(14f, -6f), ONE_UP)
            }
        }
    }
    when (pose) {
        Pose.VANAKKAM -> {
            arm(true, Offset(225f, 1010f), Offset(480f, 985f)); arm(false, Offset(855f, 1010f), Offset(600f, 985f))
            translate(540f, 905f + bow / 3) {
                skin(null, "M-20 60C-34 0 -26 -90 -8 -128" to 44f, "M20 60C34 0 26 -90 8 -128" to 44f, "M-32 44L-44 -18" to 26f, "M32 44L44 -18" to 26f)
                line("M0 78V-138", Shade, 8f)
            }
        }
        Pose.THUMB -> arm(false, Offset(890f, 1010f), Offset(790f, 880f), swing * 8) { hand(765f, 835f, -6f, big = 1.15f) { thumb() } }
        Pose.POINT -> arm(false, Offset(925f, 900f), Offset(820f, 800f), swing * 9) { hand(790f, 800f, 186f, big = 1.1f) { finger() } }
        Pose.THINK -> arm(false, Offset(840f, 1030f), Offset(690f, 890f), swing * 4) { hand(668f, 852f, -28f, big = .95f) { finger() } }
        Pose.LISTEN -> arm(false, Offset(925f, 945f), Offset(830f, 740f), swing * 4) { hand(806f, 655f, -8f, -1f) { cupped() } }
        Pose.WRITE -> {
            arm(true, Offset(215f, 1010f), Offset(330f, 960f))
            withTransform({ translate(470f, 925f); rotate(-6f, Offset.Zero) }) {
                box(-150f, -96f, 290f, 190f, 14f, Color(0xFFB3262E))
                box(-138f, -88f, 130f, 172f, 6f, Color.White); box(0f, -88f, 130f, 172f, 6f, Color.White)
                lines(-124f, LINES.toFloat())
                val turned = ((page - WRITING) / (1 - WRITING)).coerceIn(0f, 1f)
                // The full page swings over the middle and becomes the left one, so the loop has no seam.
                if (turned == 0f) lines(20f, page / WRITING * LINES)
                else scale(cos(turned * PI.toFloat()), 1f, Offset(-4f, 0f)) {
                    box(0f, -88f, 130f, 172f, 6f, if (turned < .5f) Color.White else Fold.copy(alpha = 1 - (turned - .5f) * 2).compositeOver(Color.White))
                    lines(20f, LINES.toFloat())
                }
            }
            hand(318f, 960f, 80f, big = .85f) { grip() }
            // From where the pencil's point rests in the drawing to where it writes now, turned with the book.
            val (dx, dy) = pen - Offset(75f, 75f)
            val by = Offset(dx * .9945f + dy * .1045f, dy * .9945f - dx * .1045f)
            arm(false, Offset(880f, 1010f), Offset(700f, 945f) + by, inFront = true) {
                translate(by.x, by.y) {
                    hand(620f, 905f, -142f, big = .62f) { pencil() }
                    hand(668f, 925f, -20f, -1f, .95f) { grip() }
                }
            }
        }
        Pose.ILLA -> {
            arm(true, Offset(190f, 985f), Offset(170f, 850f), swing * 9) { hand(160f, 790f, -32f) { open() } }
            arm(false, Offset(890f, 985f), Offset(910f, 850f), -swing * 9) { hand(920f, 790f, 32f, -1f) { open() } }
        }
        Pose.MEESAI -> arm(false, Offset(900f, 960f), Offset(740f, 740f), swing * 5) { hand(716f, 700f, 0f) { skin(PINCH, "M10 10L-44 -22" to 30f, "M16 30L-38 2" to 30f) } }
    }
}
