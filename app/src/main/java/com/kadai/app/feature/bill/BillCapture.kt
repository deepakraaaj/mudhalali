package com.kadai.app.feature.bill

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.kadai.app.KadaiApp
import com.kadai.app.R
import com.kadai.app.kadai
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Ink
import com.kadai.app.ui.LineButton
import com.kadai.app.ui.LocalToasts
import com.kadai.app.ui.Page
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class CaptureUi(val pages: List<String> = emptyList(), val busy: Boolean = false, val problem: Problem? = null)
enum class Problem { BAD_FILE, TOO_MANY, PHOTO }

class BillCaptureVm(private val app: KadaiApp) : ViewModel() {
    val desk = BillDesk.of(app)
    private val state = MutableStateFlow(CaptureUi())
    val ui: StateFlow<CaptureUi> = state

    private fun name() = "${UUID.randomUUID()}.jpg"
    private fun room() = MAX_PAGES - state.value.pages.size

    /** Work on one picture at a time: two at once could exhaust a small phone. */
    private fun work(failure: Problem, block: suspend () -> Pair<List<File>, Boolean>) {
        if (state.value.busy) return
        state.update { it.copy(busy = true, problem = null) }
        viewModelScope.launch {
            try {
                val (files, cut) = block()
                state.update { CaptureUi(it.pages + files.map(File::getPath), false, if (cut) Problem.TOO_MANY else null) }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("Kadai", "Bill page not taken", e)
                state.update { it.copy(busy = false, problem = failure) }
            } catch (e: OutOfMemoryError) {
                Log.w("Kadai", "Bill page too large", e)
                state.update { it.copy(busy = false, problem = failure) }
            }
        }
    }

    fun photo(shot: File) = work(Problem.PHOTO) {
        withContext(Dispatchers.IO) {
            try { listOf(File(desk.folder.apply { mkdirs() }, name()).also { storePhoto(shot, it) }) to false } finally { shot.delete() }
        }
    }

    fun import(uris: List<Uri>) = work(Problem.BAD_FILE) {
        var cut = false
        val all = mutableListOf<File>()
        for (uri in uris) {
            if (room() - all.size <= 0) { cut = true; break }
            val (files, more) = importPages(app, uri, desk.folder, ::name, room() - all.size)
            all += files
            cut = cut || more
        }
        all to cut
    }

    fun photoFailed() = state.update { it.copy(problem = Problem.PHOTO) }
    fun told() = state.update { it.copy(problem = null) }

    fun remove(page: String) {
        state.update { it.copy(pages = it.pages - page) }
        File(page).delete()
    }

    fun read(): Long = desk.start(state.value.pages.map(::File)).also { state.value = CaptureUi() }
    fun byHand(): Long = desk.start(emptyList())

    override fun onCleared() = state.value.pages.forEach { File(it).delete() }
}

@Composable
fun BillCaptureScreen(onBack: () -> Unit, onOpen: (Long) -> Unit) {
    val app = kadai()
    val vm = viewModel { BillCaptureVm(app) }
    val ui by vm.ui.collectAsStateWithLifecycle()
    val drafts by vm.desk.drafts.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val toasts = LocalToasts.current
    val words = mapOf(
        Problem.BAD_FILE to stringResource(R.string.bill_bad_file), Problem.PHOTO to stringResource(R.string.bill_photo_failed),
        Problem.TOO_MANY to stringResource(R.string.bill_too_many, MAX_PAGES),
    )
    LaunchedEffect(ui.problem) { ui.problem?.let { toasts.failed(words.getValue(it)); vm.told() } }

    var allowed by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }
    LaunchedEffect(Unit) { if (!allowed) ask.launch(Manifest.permission.CAMERA) }
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(MAX_PAGES)) { if (it.isNotEmpty()) vm.import(it) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { if (it != null) vm.import(listOf(it)) }

    val camera = remember {
        LifecycleCameraController(context).apply {
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            imageCaptureMode = ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY
            // Enough for small print, without a 50 megapixel file to unpack.
            imageCaptureResolutionSelector = ResolutionSelector.Builder()
                .setResolutionStrategy(ResolutionStrategy(Size(2560, 1920), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)).build()
        }
    }
    BillCapture(
        ui, drafts.orEmpty(), allowed, onBack,
        onAllow = { ask.launch(Manifest.permission.CAMERA) },
        onShoot = {
            val shot = File.createTempFile("shot", ".jpg", context.cacheDir)
            camera.takePicture(
                ImageCapture.OutputFileOptions.Builder(shot).build(), ContextCompat.getMainExecutor(context),
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(done: ImageCapture.OutputFileResults) = vm.photo(shot)
                    override fun onError(e: ImageCaptureException) { Log.w("Kadai", "Camera", e); shot.delete(); vm.photoFailed() }
                },
            )
        },
        onPhotos = { photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        onFile = { file.launch(arrayOf("application/pdf", "image/*")) },
        onByHand = { onOpen(vm.byHand()) }, onRemove = vm::remove, onRead = { onOpen(vm.read()) }, onOpen = onOpen,
    ) {
        val owner = LocalLifecycleOwner.current
        DisposableEffect(owner) {
            try { camera.bindToLifecycle(owner) } catch (e: IllegalStateException) { Log.w("Kadai", "No camera", e); vm.photoFailed() }
            onDispose { camera.unbind() }
        }
        AndroidView({ PreviewView(it).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE; controller = camera } }, Modifier.fillMaxSize())
    }
}

@Composable
fun BillCapture(
    ui: CaptureUi, drafts: List<Draft>, allowed: Boolean, onBack: () -> Unit, onAllow: () -> Unit, onShoot: () -> Unit, onPhotos: () -> Unit, onFile: () -> Unit,
    onByHand: () -> Unit, onRemove: (String) -> Unit, onRead: () -> Unit, onOpen: (Long) -> Unit, preview: @Composable () -> Unit,
) = Page(stringResource(R.string.bill_title), onBack, Modifier.fillMaxSize()) {
    if (drafts.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().padding(bottom = 10.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(drafts, key = { it.id }) { DraftCard(it) { onOpen(it.id) } }
    }
    Box(Modifier.weight(1f).fillMaxWidth().background(Ink.dark), Alignment.Center) {
        if (allowed) {
            preview()
            if (ui.pages.isEmpty()) Text(
                stringResource(R.string.bill_hint), Modifier.align(Alignment.TopCenter).padding(12.dp).background(Color.Black.copy(alpha = .55f), RoundedCornerShape(12.dp)).padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.titleSmall, color = Color.White, textAlign = TextAlign.Center,
            )
        } else Column(Modifier.padding(32.dp), Arrangement.spacedBy(18.dp), Alignment.CenterHorizontally) {
            Text(stringResource(R.string.bill_camera_off), style = MaterialTheme.typography.bodyLarge, color = Color.White, textAlign = TextAlign.Center)
            LineButton(stringResource(R.string.bill_allow), onAllow)
        }
        if (ui.pages.isNotEmpty()) LazyRow(Modifier.align(Alignment.BottomStart).padding(10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ui.pages, key = { it }) { page -> Thumb(page) { onRemove(page) } }
        }
    }
    Column(Modifier.background(Ink.paper).padding(14.dp), Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Side(Icons.Rounded.PhotoLibrary, stringResource(R.string.bill_gallery), Modifier.weight(1f), onPhotos)
            Side(Icons.Rounded.PictureAsPdf, "PDF", Modifier.weight(1f), onFile)
            val take = stringResource(R.string.bill_take)
            Box(Modifier.width(96.dp), Alignment.Center) {
                Box(
                    Modifier.size(76.dp).border(4.dp, if (allowed) Ink.brand else Ink.line, CircleShape).padding(8.dp).clip(CircleShape).background(if (allowed) Ink.brand else Ink.line)
                        .clickable(enabled = allowed && !ui.busy && ui.pages.size < MAX_PAGES, role = Role.Button, onClick = onShoot).semantics { contentDescription = take },
                    Alignment.Center,
                ) { if (ui.busy) CircularProgressIndicator(Modifier.size(30.dp), Color.White, 3.dp) }
            }
            Side(Icons.Rounded.Edit, stringResource(R.string.bill_by_hand), Modifier.weight(2f), onByHand)
        }
        AnimatedVisibility(ui.pages.isNotEmpty(), enter = fadeIn(tween(160)) + slideInVertically(tween(200)) { it / 2 }) {
            BigButton(stringResource(R.string.bill_read), onRead, enabled = !ui.busy)
        }
    }
}

@Composable
private fun Side(icon: ImageVector, text: String, modifier: Modifier, onClick: () -> Unit) = Column(
    modifier.clip(RoundedCornerShape(10.dp)).clickable(role = Role.Button, onClick = onClick).heightIn(min = 60.dp).padding(4.dp), Arrangement.Center, Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(28.dp), Ink.brand)
    Text(text, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 2)
}

@Composable
private fun Thumb(page: String, onRemove: () -> Unit) = Box(Modifier.size(72.dp, 92.dp)) {
    AsyncImage(File(page), null, Modifier.fillMaxSize().clip(RoundedCornerShape(6.dp)).border(2.dp, Color.White, RoundedCornerShape(6.dp)), contentScale = ContentScale.Crop)
    val remove = stringResource(R.string.bill_remove_page)
    Box(Modifier.align(Alignment.TopEnd).size(48.dp).clickable(role = Role.Button, onClick = onRemove).semantics { contentDescription = remove }, Alignment.TopEnd) {
        Icon(Icons.Rounded.Close, null, Modifier.padding(5.dp).size(24.dp).background(Ink.dark, CircleShape).padding(3.dp), Color.White)
    }
}

/** A bill left half way. */
@Composable
private fun DraftCard(draft: Draft, onClick: () -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(16.dp)).background(Ink.paper).clickable(role = Role.Button, onClick = onClick).heightIn(min = 68.dp).padding(10.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    if (draft.pages.isNotEmpty()) AsyncImage(File(draft.pages[0]), null, Modifier.size(40.dp, 48.dp).clip(RoundedCornerShape(4.dp)).background(Ink.field), contentScale = ContentScale.Crop)
    else Icon(Icons.Rounded.Edit, null, Modifier.padding(8.dp).size(24.dp))
    Column(Modifier.width(190.dp)) {
        Text(draft.supplierName.ifBlank { stringResource(R.string.bill_title) }, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (draft.state == DraftState.READING) CircularProgressIndicator(Modifier.size(14.dp), Ink.soft, 2.dp) else Icon(Icons.Rounded.Edit, null, Modifier.size(16.dp), Ink.amberText)
            Text(
                stringResource(when (draft.state) { DraftState.READING -> R.string.bill_reading; DraftState.READY -> R.string.bill_unfinished; DraftState.UNREADABLE -> R.string.bill_unreadable }),
                style = MaterialTheme.typography.labelMedium, color = if (draft.state == DraftState.READING) Ink.soft else Ink.amberText, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
