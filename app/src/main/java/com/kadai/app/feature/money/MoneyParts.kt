package com.kadai.app.feature.money

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kadai.app.R
import com.kadai.app.data.Party
import com.kadai.app.kadai
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.priceStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// ---- Words ----

/** "Today", "Yesterday", "3 Dec", and the year when it is far enough away to be unclear. */
@Composable @ReadOnlyComposable
fun dayText(day: Long, today: Long): String = when (day) {
    today -> stringResource(R.string.today)
    today - 1 -> stringResource(R.string.money_yesterday)
    today + 1 -> stringResource(R.string.tomorrow)
    else -> dateText(day, today)
}

@Composable @ReadOnlyComposable
fun dateText(day: Long, today: Long): String {
    val pattern = if (abs(day - today) < 180) "d MMM" else "d MMM yyyy"
    return LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern(pattern, LocalConfiguration.current.locales[0]))
}

// ---- Writing ----

/** Runs a change that must finish even when the screen closes, and says so when it could not be saved. */
@Composable
fun rememberWrite(): (suspend () -> Unit) -> Unit {
    val app = kadai()
    val toasts = LocalToasts.current
    val failed = stringResource(R.string.money_not_saved)
    return { work ->
        app.scope.launch {
            try {
                work()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                toasts.failed(failed)
            }
        }
    }
}

// ---- Pieces ----

@Composable
fun Label(text: String, modifier: Modifier = Modifier, color: Color = Ink.soft) = Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = color)

@Composable
fun Amount(text: String, modifier: Modifier = Modifier, size: TextUnit = 22.sp, color: Color = Ink.dark) = Text(text, modifier, style = priceStyle(size, color), maxLines = 1)

/** A white card on the pale wall. */
@Composable
fun Paper(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.part(first = true, last = true).fillMaxWidth().padding(16.dp), Arrangement.spacedBy(10.dp), content = content)

/** One row of a white block: only the ends of the block are round. */
fun Modifier.part(first: Boolean, last: Boolean): Modifier {
    val top = if (first) 16.dp else 0.dp
    val bottom = if (last) 16.dp else 0.dp
    return padding(horizontal = 12.dp).clip(RoundedCornerShape(top, top, bottom, bottom)).background(Ink.paper)
}

/** The thin line between two rows of a white block. */
@Composable
fun RowLine(start: Dp = 14.dp) = HorizontalDivider(Modifier.padding(horizontal = 12.dp).background(Ink.paper).padding(start = start, end = 14.dp), color = Ink.line)

/** White that steps back a little, for second words on the dark result of a closed day. */
val onHead = Color.White.copy(alpha = .82f)

/** A warning on that dark result, where red cannot be read. */
val warnOnHead = Color(0xFFFFD08A)

/** Letters and washes away from red, amber and green, which mean something here. */
private val faces = listOf(
    Color(0xFFDCE6F3) to Color(0xFF2C4F7C), Color(0xFFE8E1F2) to Color(0xFF5A4482), Ink.brandSoft to Ink.brand,
    Color(0xFFE8E5DE) to Color(0xFF585042), Color(0xFFD8EAF1) to Color(0xFF1D5A72),
)

/** Stands for a person, so a known one is found by letter and colour without reading the name. */
@Composable
fun Face(party: Party, size: Dp = 44.dp) {
    val (wash, ink) = faces[(party.id % faces.size).toInt()]
    Box(Modifier.size(size).background(wash, CircleShape).clearAndSetSemantics { }, Alignment.Center) {
        Text(initial(party.name), style = MaterialTheme.typography.titleMedium, color = ink, maxLines = 1)
    }
}

/** Counts to a new amount, so a change is seen to happen. */
@Composable
fun rolling(paise: Long, start: Long = paise): Long {
    val way = remember { Animatable(1f) }
    var from by remember { mutableLongStateOf(start) }
    var to by remember { mutableLongStateOf(start) }
    fun now() = if (way.value == 1f) to else from + ((to - from) * way.value.toDouble()).toLong() / 100 * 100
    LaunchedEffect(paise) {
        if (paise == to) return@LaunchedEffect
        from = now(); way.snapTo(0f); to = paise
        way.animateTo(1f, tween(400))
    }
    return now()
}

/** A picture over a word: something to add, or one kind of many. */
@Composable
fun Tile(icon: ImageVector, text: String, modifier: Modifier = Modifier, selected: Boolean? = null, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(14.dp)).background(if (selected == null) Ink.paper else if (selected) Ink.brand else Ink.field)
        .then(if (selected == null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick))
        .padding(horizontal = 4.dp, vertical = 8.dp),
    Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
) {
    val ink = if (selected == true) Color.White else Ink.dark
    if (selected != null) Icon(icon, null, Modifier.size(24.dp), ink)
    else Box(Modifier.size(44.dp).background(Ink.brandSoft, CircleShape), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), Ink.brand) }
    Text(text, style = MaterialTheme.typography.labelMedium, color = ink, textAlign = TextAlign.Center)
}

/** A short remark with an icon, so it does not depend on its colour. */
@Composable
fun Remark(text: String, icon: ImageVector, color: Color, modifier: Modifier = Modifier) = Row(modifier, Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
    Icon(icon, null, Modifier.size(18.dp), color)
    Text(text, style = MaterialTheme.typography.labelMedium, color = color)
}

@Composable
fun Field(
    value: String, onValue: (String) -> Unit, @StringRes label: Int, modifier: Modifier = Modifier,
    keyboard: KeyboardOptions = KeyboardOptions.Default, onMic: (() -> Unit)? = null, warning: String? = null, color: Color = Ink.paper,
) = TextField(
    value, onValue, modifier.fillMaxWidth(), textStyle = MaterialTheme.typography.bodyLarge, singleLine = true, shape = RoundedCornerShape(14.dp),
    label = { Text(stringResource(label), color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis) },
    trailingIcon = onMic?.let { { MicButton(it) } }, keyboardOptions = keyboard,
    supportingText = warning?.let { { Remark(it, Icons.Rounded.Warning, Ink.amberText) } },
    colors = TextFieldDefaults.colors(
        focusedContainerColor = color, unfocusedContainerColor = color, cursorColor = Ink.brand,
        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
    ),
)

/** The white search box in a dark head. */
@Composable
fun SearchField(text: String, onText: (String) -> Unit, onMic: () -> Unit, @StringRes hint: Int, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    BasicTextField(
        text, onText, modifier.fillMaxWidth(), singleLine = true, textStyle = MaterialTheme.typography.bodyLarge, cursorBrush = SolidColor(Ink.brand),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { focus.clearFocus() }),
    ) { field ->
        Row(Modifier.heightIn(min = 52.dp).background(Ink.field, RoundedCornerShape(14.dp)).padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f), Alignment.CenterStart) {
                if (text.isEmpty()) Text(stringResource(hint), style = MaterialTheme.typography.bodyLarge, color = Ink.soft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                field()
            }
            if (text.isEmpty()) MicButton(onMic)
            else IconButton({ onText("") }, Modifier.size(48.dp)) { Icon(Icons.Rounded.Close, stringResource(R.string.delete), tint = Ink.dark) }
        }
    }
}

@Composable
fun MicButton(onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(Icons.Rounded.Mic, stringResource(R.string.money_speak), tint = Ink.dark) }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Sheet(onClose: () -> Unit, content: @Composable () -> Unit) = ModalBottomSheet(
    onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper, dragHandle = null,
) { Column(Modifier.verticalScroll(rememberScrollState())) { content() } }

@Composable
fun Confirm(title: String, text: String, action: String, onYes: () -> Unit, onClose: () -> Unit) = AlertDialog(
    onClose, containerColor = Ink.paper, shape = RoundedCornerShape(14.dp),
    title = { Text(title, style = MaterialTheme.typography.titleLarge) }, text = { Text(text, style = MaterialTheme.typography.bodyMedium) },
    confirmButton = { TextButton({ onClose(); onYes() }, Modifier.heightIn(min = 48.dp)) { Text(action, style = MaterialTheme.typography.labelLarge, color = Ink.redText) } },
    dismissButton = { TextButton(onClose, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.cancel), style = MaterialTheme.typography.labelLarge) } },
)

// ---- Other apps ----

/** Opens [text] in WhatsApp for this number, or lets the person choose an app when the number or WhatsApp is missing. */
fun Context.remind(phone: String, text: String) {
    val mobile = indianMobile(phone)
    if (mobile != null) for (app in listOf("com.whatsapp", "com.whatsapp.w4b")) {
        try {
            return startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(whatsAppLink(mobile, text))).setPackage(app))
        } catch (_: ActivityNotFoundException) {
            // Try the next one.
        }
    }
    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null))
}

@Composable
fun rememberCall(): (String) -> Unit {
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val missing = stringResource(R.string.money_no_app)
    return { phone ->
        try {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", phone, null)))
        } catch (_: ActivityNotFoundException) {
            toasts.warn(missing)
        }
    }
}

/** The phone's own contact list. It hands over only the one chosen, so no permission is needed. */
@Composable
fun rememberPickContact(onPicked: (name: String, phone: String) -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onPicked)
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val missing = stringResource(R.string.money_no_app)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data ?: return@rememberLauncherForActivityResult
        try {
            context.contentResolver.query(uri, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER), null, null, null)?.use {
                if (it.moveToFirst()) latest(it.getString(0).orEmpty(), it.getString(1).orEmpty())
            }
        } catch (_: SecurityException) {
            toasts.warn(missing)
        }
    }
    return {
        try {
            launcher.launch(Intent(Intent.ACTION_PICK, Phone.CONTENT_URI))
        } catch (_: ActivityNotFoundException) {
            toasts.warn(missing)
        }
    }
}
