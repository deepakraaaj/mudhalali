package com.kadai.app

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KadaiTheme
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Toasts
import java.io.File

typealias Phone = AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity>

/**
 * Pictures of screens without a phone. Use with
 * `@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE) @Config(qualifiers = SMALL_PHONE)`
 * and `createAndroidComposeRule<ComponentActivity>()`. Add "ta-" in front of the qualifiers for Tamil.
 * PNGs land in app/build/shots, or in the folder named by the SHOTS environment variable.
 */
const val SMALL_PHONE = "w360dp-h720dp-xhdpi"

fun Phone.show(content: @Composable () -> Unit) = activity.runOnUiThread {
    activity.setContent {
        KadaiTheme {
            CompositionLocalProvider(LocalToasts provides Toasts(SnackbarHostState(), rememberCoroutineScope(), "Undo")) {
                Box(Modifier.fillMaxSize().background(Ink.wall)) { content() }
            }
        }
    }
}

/** Photos are read on another thread: give them time to arrive before taking a picture. */
fun Phone.photos() = repeat(12) { Thread.sleep(40); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); waitForIdle() }

fun Phone.shot(name: String) {
    waitForIdle()
    val view = activity.window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    runOnUiThread { view.draw(Canvas(bitmap)) }
    File(System.getProperty("shots")!!, "$name.png").apply { parentFile!!.mkdirs() }.outputStream()
        .use { bitmap.compress(Bitmap.CompressFormat.PNG, 90, it) }
}
