package com.kadai.app.feature.setup

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PriorityHigh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import com.kadai.app.Prefs
import com.kadai.app.R
import com.kadai.app.kadai
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.MoneyGate
import com.kadai.app.ui.PIN_LENGTH
import com.kadai.app.ui.Page
import com.kadai.app.ui.PinDots
import com.kadai.app.ui.PinKeys
import com.kadai.app.ui.pinWaitText
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class PinVm(private val prefs: Prefs, task: PinTask) : ViewModel() {
    private val _flow = MutableStateFlow(PinFlow.start(task, prefs.hasPin))
    val flow: StateFlow<PinFlow> = _flow

    fun entered(pin: String) = move(_flow.value.entered(pin) { MoneyGate.accepts(it, prefs) })
    fun ownerProved() = move(_flow.value.ownerProved())

    private fun move(next: PinFlow) {
        if (next.step == PinStep.DONE) { prefs.setPin(next.newPin); MoneyGate.unlocked = false }
        _flow.value = next
    }
}

@Composable
fun PinRoute(task: PinTask, nav: NavController) {
    val app = kadai()
    val vm: PinVm = viewModel { PinVm(app.prefs, task) }
    val flow by vm.flow.collectAsStateWithLifecycle()
    val toasts = LocalToasts.current
    val done = stringResource(if (task == PinTask.REMOVE) R.string.setup_pin_removed else R.string.setup_pin_saved)
    var noPhoneLock by remember { mutableStateOf(false) }

    val keyguard = LocalContext.current.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager
    val unlock = rememberLauncherForActivityResult(StartActivityForResult()) { if (it.resultCode == Activity.RESULT_OK) vm.ownerProved() }
    val title = stringResource(R.string.setup_pin_forgot)
    val why = stringResource(R.string.setup_pin_forgot_why)

    LaunchedEffect(flow.step) { if (flow.step == PinStep.DONE) { toasts.say(done); nav.popBackStack() } }
    PinScreen(flow, noPhoneLock, vm::entered, { nav.popBackStack() }, if (flow.step == PinStep.OLD) MoneyGate.waitSeconds() else 0) {
        @Suppress("DEPRECATION") // The replacement needs a library this app does not carry.
        val ask: Intent? = keyguard.createConfirmDeviceCredentialIntent(title, why)
        if (ask == null) noPhoneLock = true else unlock.launch(ask)
    }
}

@Composable
fun PinScreen(flow: PinFlow, noPhoneLock: Boolean, onPin: (String) -> Unit, onBack: () -> Unit, wait: Long = 0, onForgot: () -> Unit) = Page(stringResource(R.string.setup_pin), onBack, Modifier.fillMaxSize()) {
    var typed by remember(flow) { mutableStateOf("") }
    val bad = flow.problem != null || wait > 0
    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp), Arrangement.spacedBy(16.dp, Alignment.CenterVertically), Alignment.CenterHorizontally) {
        RoundIcon(if (bad) Icons.Rounded.PriorityHigh else Icons.Rounded.Lock, ink = if (bad) Ink.redText else Ink.brand, back = if (bad) Color(0xFFFBE3E2) else Ink.brandSoft)
        Text(
            if (wait > 0) pinWaitText(wait) else stringResource(
                when {
                    flow.problem == PinProblem.WRONG -> R.string.pin_wrong
                    flow.problem == PinProblem.DIFFERENT -> R.string.setup_pin_different
                    flow.step == PinStep.OLD -> R.string.setup_pin_old
                    flow.step == PinStep.AGAIN -> R.string.setup_pin_again
                    else -> R.string.setup_pin_new
                },
            ),
            style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center, color = if (bad) Ink.redText else Ink.dark,
        )
        PinDots(typed.length)
        when {
            flow.step == PinStep.OLD && noPhoneLock -> Text(stringResource(R.string.setup_pin_no_lock), style = MaterialTheme.typography.bodyMedium, color = Ink.redText, textAlign = TextAlign.Center)
            flow.step == PinStep.OLD -> QuietButton(stringResource(R.string.setup_pin_forgot), onForgot)
            flow.step == PinStep.NEW -> Text(stringResource(R.string.setup_pin_why), style = MaterialTheme.typography.bodyMedium, color = Ink.soft, textAlign = TextAlign.Center)
        }
    }
    Box(Modifier.background(Ink.paper, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)).padding(16.dp)) {
        PinKeys(typed, wait) { next -> if (next.length == PIN_LENGTH) { typed = ""; onPin(next) } else typed = next }
    }
}
