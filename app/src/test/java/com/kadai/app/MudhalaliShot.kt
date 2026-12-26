package com.kadai.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.MudhalaliBusy
import com.kadai.app.ui.Pose
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class MudhalaliShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    @OptIn(ExperimentalLayoutApi::class)
    @Test fun `all his gestures`() {
        phone.show { FlowRow(Modifier.padding(8.dp), Arrangement.spacedBy(8.dp), Arrangement.spacedBy(8.dp)) { for (p in Pose.entries) Mudhalali(p, size = 164.dp) } }
        phone.shot("mudhalali")
    }

    @Test fun `he moves when tapped and then stands still again`() {
        phone.show { Mudhalali(Pose.ILLA, Modifier.testTag("man")) }
        fun look(): Bitmap = phone.activity.window.decorView.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { b -> phone.runOnUiThread { v.draw(Canvas(b)) } } }
        phone.waitForIdle(); val still = look()
        phone.mainClock.autoAdvance = false
        phone.onNodeWithTag("man").performTouchInput { click() }
        phone.mainClock.advanceTimeBy(400); assertFalse("moving", still.sameAs(look()))
        phone.mainClock.autoAdvance = true; phone.waitForIdle(); assertTrue("still", still.sameAs(look()))
    }

    /** Pictures along one round, to look at: app/build/shots/busy-*.png. The last must meet the first. */
    @Test fun `the loader goes on by itself`() {
        phone.mainClock.autoAdvance = false
        phone.show { MudhalaliBusy(size = 200.dp) }
        fun look(): Bitmap = phone.activity.window.decorView.let { v -> Bitmap.createBitmap(v.width, v.height, Bitmap.Config.ARGB_8888).also { b -> phone.runOnUiThread { v.draw(Canvas(b)) } } }
        val frames = (0..9).map { phone.mainClock.advanceTimeBy(320); look() }
        for (i in 1..9) assertFalse("frame $i moved", frames[i].sameAs(frames[i - 1]))
        val all = Bitmap.createBitmap(5 * 400, 2 * 400, Bitmap.Config.ARGB_8888)
        frames.forEachIndexed { i, f -> Canvas(all).drawBitmap(f, (i % 5 * 400).toFloat(), (i / 5 * 400).toFloat(), null) }
        java.io.File(System.getProperty("shots")!!, "busy.png").apply { parentFile!!.mkdirs() }.outputStream().use { all.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
}
