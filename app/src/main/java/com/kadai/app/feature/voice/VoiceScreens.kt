package com.kadai.app.feature.voice

import android.content.res.Resources
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kadai.app.R
import com.kadai.app.data.PartyKind
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.qty
import com.kadai.app.kadai
import com.kadai.app.ui.Go
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.moneyVisible
import com.kadai.app.ui.names
import com.kadai.app.ui.rememberListen
import com.kadai.app.ui.rememberSpeak
import com.kadai.app.ui.stock

fun NavGraphBuilder.voiceScreens(nav: NavController) {
    composable(Go.VOICE) { VoiceScreen(nav) }
}

@Composable
private fun VoiceScreen(nav: NavController) {
    val app = kadai()
    val model = viewModel { VoiceModel(app.shop, app.scope, createSavedStateHandle()) }
    val state by model.state.collectAsStateWithLifecycle()
    val people by model.people.collectAsStateWithLifecycle()
    val words = LocalResources.current
    val language = app.prefs.language
    val toasts = LocalToasts.current
    val speak = rememberSpeak()
    val listen = rememberListen { model.heard(it) }
    val moneyShown = moneyVisible()
    var editing by remember { mutableStateOf<Part?>(null) }

    // Listen as soon as the screen opens, but not again on the way back from another screen.
    var greeted by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) { if (!greeted) { greeted = true; listen() } }

    LaunchedEffect(state, moneyShown) {
        if (state == model.spoken) return@LaunchedEffect
        words.aloud(state, language, moneyShown)?.let { model.spoken = state; speak(it) }
    }

    BackHandler(state != VoiceState.Ready || editing != null) { if (editing != null) editing = null else model.reset() }

    fun save(draft: Draft) = model.save(
        draft,
        onDone = { undo -> toasts.say(words.getString(R.string.voice_saved, words.summary(draft, language)), undo) },
        onFail = { toasts.failed(words.getString(R.string.voice_failed)) },
    )

    // The part being corrected travels with the state, so the screen fading out keeps showing its own content.
    AnimatedContent(
        state to editing, label = "voice", contentKey = { (s, part) -> part ?: s::class },
        transitionSpec = { (fadeIn(tween(160)) + scaleIn(tween(180), .98f)) togetherWith fadeOut(tween(80)) },
    ) { (now, part) ->
        when (now) {
            VoiceState.Ready -> ReadyScreen({ nav.popBackStack() }, listen) { model.heard(listOf(it)) }
            is VoiceState.Card -> if (part != null) PartEditor(
                part, now.draft, people, language, moneyShown, model::search, onClose = { editing = null },
                onChange = { model.change(it); editing = null }, onItem = { model.chooseItem(now.draft, it); editing = null },
            ) else CardScreen(
                now.draft, language, moneyShown, onBack = model::reset, onListen = listen, onEdit = { editing = it }, onChange = model::change,
                onItem = { model.chooseItem(now.draft, it) }, onSave = ::save,
            )
            is VoiceState.ItemAnswer -> ItemAnswerScreen(
                now, language, model::reset, listen, onChoose = { model.showItem(it) }, onOpen = { nav.navigate(Go.product(it)) }, onAdd = { nav.navigate(Go.edit(name = it)) },
                onAsked = { model.change(Draft(DraftKind.ASKED, now.said, note = it)) },
            )
            is VoiceState.OwedAnswer -> OwedAnswerScreen(now, moneyShown, model::reset, listen, model::showPerson, onOpen = { nav.navigate(Go.party(it)) }, onAdd = { nav.navigate(Go.editParty(PartyKind.CUSTOMER.name)) })
            is VoiceState.TodayAnswer -> TodayAnswerScreen(now, model::reset, listen)
            is VoiceState.Stocked -> StockedScreen(now, language, model::reset) { model.reset(); nav.navigate(Go.expiry(now.batchId)) }
            is VoiceState.Lost -> LostScreen(now, model::reset, listen) { model.heard(listOf(it)) }
        }
    }
}

private fun plainRupees(paise: Long) = (paise * 10).qty()

/** The answer in words, or null when there is nothing to say. Day totals and what the shop owes are never spoken while the PIN hides them. */
internal fun Resources.aloud(state: VoiceState, language: String, moneyShown: Boolean): String? = when (state) {
    is VoiceState.ItemAnswer -> state.item?.let { p ->
        val name = p.names(language).first
        when {
            state.aboutStock && p.stockMilli > 0 -> getString(R.string.voice_say_stock, name, stock(p.stockMilli, p.unit, state.packs))
            state.aboutStock -> getString(if (p.countedAt == null) R.string.voice_say_unknown else R.string.voice_say_finished, name)
            p.pricePaise <= 0 -> getString(R.string.voice_say_no_price, name)
            else -> getString(
                when (p.unit) { SellUnit.PIECE -> R.string.voice_say_price; SellUnit.KG -> R.string.voice_say_price_kg; SellUnit.LITRE -> R.string.voice_say_price_litre },
                name, plainRupees(p.pricePaise),
            )
        }
    }
    is VoiceState.OwedAnswer -> state.person?.let { p ->
        when {
            p.kind == PartyKind.SUPPLIER && !moneyShown -> null
            p.balancePaise == 0L -> getString(R.string.voice_say_no_debt, p.name)
            p.balancePaise < 0 -> getString(R.string.voice_say_advance, p.name, plainRupees(-p.balancePaise))
            else -> getString(if (p.kind == PartyKind.CUSTOMER) R.string.voice_say_owes else R.string.voice_say_we_owe, p.name, plainRupees(p.balancePaise))
        }
    }
    is VoiceState.TodayAnswer -> if (!moneyShown) null else state.day.result.let {
        getString(if (it.isClosed) R.string.voice_say_today else R.string.voice_say_today_least, plainRupees(it.total))
    }
    else -> null
}
