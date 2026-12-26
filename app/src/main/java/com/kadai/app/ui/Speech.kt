package com.kadai.app.ui

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.kadai.app.R
import com.kadai.app.kadai
import java.util.Locale

/**
 * Opens the phone's own voice typing in the app's language. [onHeard] gets every version the phone
 * thinks it heard, best first. Needs no microphone permission because the phone's screen does the listening.
 */
@Composable
fun rememberListen(onHeard: (List<String>) -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onHeard)
    val language = kadai().prefs.language
    val toasts = LocalToasts.current
    val missing = stringResource(R.string.no_voice)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val heard = it.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
        if (it.resultCode == Activity.RESULT_OK && !heard.isNullOrEmpty()) latest(heard)
    }
    return {
        val tag = if (language == "ta") "ta-IN" else "en-IN"
        try {
            launcher.launch(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag).putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, tag)
                    .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5),
            )
        } catch (_: ActivityNotFoundException) {
            toasts.warn(missing)
        }
    }
}

/** Reads text aloud in the app's language. Does nothing when the phone has no such voice. */
@Composable
fun rememberSpeak(): (String) -> Unit {
    val context = LocalContext.current.applicationContext
    val language = kadai().prefs.language
    val holder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) { onDispose { holder[0]?.shutdown(); holder[0] = null } }
    return { text ->
        val say = { holder[0]?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kadai"); Unit }
        if (holder[0] != null) say() else holder[0] = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) { holder[0]?.language = Locale.forLanguageTag("$language-IN"); say() }
        }
    }
}
