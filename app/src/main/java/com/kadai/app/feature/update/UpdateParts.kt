package com.kadai.app.feature.update

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestPermission
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kadai.app.BuildConfig
import com.kadai.app.R
import com.kadai.app.feature.shelf.SheetColumn
import com.kadai.app.feature.shelf.SheetTitle
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.Mudhalali
import com.kadai.app.ui.Pose
import kotlinx.coroutines.launch

/** On the front page: a newer version when there is one, and once after updating, what it brought. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateNotice() {
    val app = kadai()
    val state by app.updates.state.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var news by remember { mutableStateOf(app.prefs.newsSeen != BuildConfig.VERSION_NAME) }
    LifecycleResumeEffect(Unit) { val looking = app.scope.launch { app.updates.look() }; onPauseOrDispose { looking.cancel() } }
    if (state.version != null) UpdateCard(state) { open = true }
    if (open) UpdateSheet { open = false }
    if (news) ModalBottomSheet({ news = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
        LaunchedEffect(Unit) { app.prefs.newsSeen = BuildConfig.VERSION_NAME }
        NewsPage(remember { app.newsHere(app.prefs.language) }) { news = false }
    }
}

@Composable
fun UpdateCard(state: UpdateState, onOpen: () -> Unit) = Row(
    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Ink.brandSoft).clickable(role = Role.Button, onClick = onOpen).fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
) {
    Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(28.dp), Ink.brand)
    Column(Modifier.weight(1f)) {
        Text(progress(state) ?: stringResource(R.string.update_ready), style = MaterialTheme.typography.titleSmall, color = Ink.brand)
        Text(stringResource(R.string.update_keeps), style = MaterialTheme.typography.bodySmall, color = Ink.soft)
    }
}

@Composable
private fun progress(state: UpdateState) = state.percent?.let { if (it < 100) stringResource(R.string.update_getting, it) else stringResource(R.string.update_putting) }

/** What the new version brings, and the button. Not on the first tap, because installing closes the app. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSheet(onClose: () -> Unit) {
    val updates = kadai().updates
    val state by updates.state.collectAsStateWithLifecycle()
    // For the note that leads back in once it is updated. It updates whatever the answer is.
    val allow = rememberLauncherForActivityResult(RequestPermission()) { updates.install() }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = Ink.paper) {
        UpdatePage(state) { if (Build.VERSION.SDK_INT >= 33) allow.launch(Manifest.permission.POST_NOTIFICATIONS) else updates.install() }
    }
}

@Composable
fun UpdatePage(state: UpdateState, onUpdate: () -> Unit) = SheetColumn {
    Mudhalali(Pose.VANAKKAM)
    SheetTitle(stringResource(R.string.update_ready))
    News(state.news)
    val doing = progress(state)
    Text(
        stringResource(when { doing != null -> R.string.update_closes; state.trouble == Trouble.DOWNLOAD -> R.string.update_no_net; state.trouble != null -> R.string.update_failed; else -> R.string.update_keeps }),
        Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyMedium, color = if (doing == null && state.trouble != null) Ink.redText else Ink.soft,
    )
    if (state.percent != null) Box(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(Ink.line)) { Box(Modifier.fillMaxWidth(state.percent / 100f).fillMaxHeight().background(Ink.brand)) }
    BigButton(doing ?: stringResource(R.string.update_now), onUpdate, enabled = doing == null)
}

@Composable
fun NewsPage(news: List<String>, onClose: () -> Unit) = SheetColumn {
    Mudhalali(Pose.MEESAI)
    SheetTitle(stringResource(R.string.update_news))
    News(news)
    BigButton(stringResource(R.string.edit_ok), onClose)
}

@Composable
private fun News(news: List<String>) = Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(8.dp)) {
    for (line in news) Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("•", style = MaterialTheme.typography.bodyLarge, color = Ink.brand)
        Text(line, style = MaterialTheme.typography.bodyLarge)
    }
}
