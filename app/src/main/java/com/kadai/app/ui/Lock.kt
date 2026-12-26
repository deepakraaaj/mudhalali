package com.kadai.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kadai.app.Prefs
import com.kadai.app.R
import com.kadai.app.kadai
import java.util.Locale
import kotlinx.coroutines.delay

const val PIN_LENGTH = 4

/** Whether the owner's PIN was entered. Locks again when the app leaves the screen. */
object MoneyGate {
    var unlocked by mutableStateOf(false)
    private var tries by mutableIntStateOf(0)

    /** Every guess at the PIN goes through here, so wrong ones are counted together. */
    fun accepts(pin: String, prefs: Prefs): Boolean = prefs.tryPin(pin).also { tries++ }

    /** Seconds until the PIN may be tried again, counting down. 0 when it may be. */
    @Composable
    fun waitSeconds(): Long {
        val prefs = kadai().prefs
        val left by produceState(prefs.pinWaitMs(), tries) {
            while (true) { value = prefs.pinWaitMs(); if (value <= 0) break; delay(minOf(value, 250)) }
        }
        return (left + 999) / 1000
    }
}

/** True when buying costs and totals may be shown: no PIN is set, or it was entered. */
@Composable
fun moneyVisible(): Boolean = MoneyGate.unlocked || !kadai().prefs.hasPin

/** Puts the PIN in front of [content]. */
@Composable
fun MoneyLock(content: @Composable () -> Unit) {
    if (moneyVisible()) return content()
    val prefs = kadai().prefs
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    val wait = MoneyGate.waitSeconds()
    Column(Modifier.fillMaxSize().padding(24.dp), Arrangement.spacedBy(24.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        Text(
            if (wait > 0) pinWaitText(wait) else stringResource(if (wrong) R.string.pin_wrong else R.string.pin_enter),
            style = MaterialTheme.typography.headlineSmall, color = if (wrong || wait > 0) Ink.redText else Ink.dark, textAlign = TextAlign.Center,
        )
        PinDots(pin.length)
        PinKeys(pin, wait, { typed ->
            pin = typed; wrong = false
            if (typed.length == PIN_LENGTH) {
                if (MoneyGate.accepts(typed, prefs)) MoneyGate.unlocked = true else { wrong = true; pin = "" }
            }
        })
    }
}

/** "0:28" is easy to read while it counts down. */
@Composable
fun pinWaitText(seconds: Long): String = stringResource(R.string.pin_wait, "%d:%02d".format(Locale.ROOT, seconds / 60, seconds % 60))

/** The number keys for a PIN, faded and dead during a [wait]. */
@Composable
fun PinKeys(pin: String, wait: Long, onPin: (String) -> Unit) =
    KeyPad(pin, { if (wait == 0L) onPin(it) }, Modifier.alpha(if (wait > 0) .35f else 1f), decimals = 0, maxDigits = PIN_LENGTH, keepZeros = true)

@Composable
fun PinDots(filled: Int) = Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
    repeat(PIN_LENGTH) { Dot(if (it < filled) Ink.dark else Ink.line, 18.dp) }
}
