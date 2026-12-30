package app.parchment.components.feedback

import androidx.compose.runtime.setValue
import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.ui.openInAppBrowser
import app.parchment.lib.api.ApiException
import app.parchment.lib.feedback.FeedbackScreenshot
import app.parchment.lib.i18n.t
import app.parchment.services.feedback.FeedbackService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * `FeedbackDialog.vue` as Material's full-screen dialog for a form: close at the start, Submit at the end of the top bar.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun FeedbackDialog(onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val service = remember { FeedbackService(container.api) }
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var boards by remember { mutableStateOf<List<FeedbackService.Board>>(emptyList()) }
    var portalLoginEnabled by remember { mutableStateOf(false) }
    var loading by remember { mutableStateOf(true) }
    var boardId by remember { mutableStateOf<String?>(null) }
    var title by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var screenshots by remember { mutableStateOf(emptyList<FeedbackScreenshot>()) }
    var submitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val messages = mapOf(
        FeedbackScreenshot.Problem.Type to t("feedback.screenshotType"),
        FeedbackScreenshot.Problem.TooLarge to t("feedback.screenshotTooLarge"),
        FeedbackScreenshot.Problem.Limit to t("feedback.screenshotLimit"),
    )
    val loadFailed = t("feedback.loadFailed")
    val submitFailed = t("feedback.submitFailed")
    val portalFailed = t("feedback.portalFailed")

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(FeedbackScreenshot.LIMIT)) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val (all, problems) = FeedbackScreenshot.add(uris.mapNotNull { readScreenshot(context, it) }, screenshots)
            screenshots = all
            problems.firstOrNull()?.let { snackbar.showSnackbar(messages.getValue(it)) }
        }
    }

    LaunchedEffect(Unit) {
        try {
            val result = service.boards()
            boards = result.boards
            portalLoginEnabled = result.portalLoginEnabled
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = loadFailed
        }
        boardId = boards.firstOrNull { it.id == container.lastFeedbackBoard }?.id ?: boards.firstOrNull()?.id
        loading = false
    }

    fun submit() {
        val board = boardId ?: return
        submitting = true
        error = null
        scope.launch {
            try {
                val url = service.submit(board, title.trim(), content.trim(), screenshots)
                container.lastFeedbackBoard = board
                container.feedbackPortal = portalLoginEnabled
                container.feedbackSubmitted.value = FeedbackSubmitted(url)
                onDismiss()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                error = e.serverMessage ?: submitFailed
            } catch (_: Exception) {
                error = submitFailed
            }
            submitting = false
        }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PageScaffold(
            topBar = {
                PageTopAppBar(
                    title = { Text(t("feedback.title")) },
                    navigationIcon = {
                        IconButton(onClick = onDismiss) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.cancel")) }
                    },
                    actions = {
                        if (submitting) {
                            CircularProgressIndicator(Modifier.padding(horizontal = 16.dp).size(20.dp), strokeWidth = 2.dp)
                        } else {
                            TextButton(onClick = ::submit, enabled = FeedbackScreenshot.canSubmit(boardId, title)) { Text(t("feedback.submit")) }
                        }
                    },
                )
            },
            snackbarHost = { SnackbarHost(snackbar) },
            modifier = Modifier.fillMaxSize(),
        ) { padding ->
            Box(Modifier.padding(padding).fillMaxSize().imePadding(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 600.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(t("feedback.description"), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (loading) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
                    if (boards.isNotEmpty()) {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            boards.forEach { board ->
                                FilterChip(selected = board.id == boardId, onClick = { boardId = board.id }, label = { Text(board.name) })
                            }
                        }
                        boards.firstOrNull { it.id == boardId }?.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        OutlinedTextField(
                            value = title,
                            onValueChange = { title = it.take(200) },
                            label = { Text(t("feedback.titleLabel")) },
                            placeholder = { Text(t("feedback.titlePlaceholder")) },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = content,
                            onValueChange = { content = it.take(9000) },
                            label = { Text(t("feedback.contentLabel")) },
                            placeholder = { Text(t("feedback.contentPlaceholder")) },
                            minLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            screenshots.forEachIndexed { i, shot -> Thumbnail(shot, t("feedback.screenshotAlt", mapOf("n" to i + 1))) { screenshots = screenshots - shot } }
                        }
                        if (screenshots.size < FeedbackScreenshot.LIMIT) {
                            FilledTonalButton(onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
                                Icon(painterResource(R.drawable.ic_add_photo), contentDescription = null, modifier = Modifier.padding(end = 8.dp).size(18.dp))
                                Text(t("feedback.addScreenshot"))
                            }
                        }
                    }
                    if (portalLoginEnabled) {
                        TextButton(onClick = {
                            scope.launch {
                                runCatching { service.portalLogin() }
                                    .onSuccess { openInAppBrowser(context, it) }
                                    .onFailure { snackbar.showSnackbar(portalFailed) }
                            }
                        }) { Text(t("feedback.openBoard")) }
                    }
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun Thumbnail(shot: FeedbackScreenshot, description: String, onRemove: () -> Unit) {
    val bitmap = remember(shot) { BitmapFactory.decodeByteArray(shot.bytes, 0, shot.bytes.size)?.asImageBitmap() } ?: return
    Box(Modifier.size(72.dp)) {
        Image(bitmap, description, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)))
        IconButton(onClick = onRemove, modifier = Modifier.align(Alignment.TopEnd).size(28.dp)) {
            Icon(
                painterResource(R.drawable.ic_close),
                contentDescription = t("feedback.removeScreenshot"),
                tint = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier.size(18.dp).background(MaterialTheme.colorScheme.inverseSurface, CircleShape).padding(2.dp),
            )
        }
    }
}

/** PNG, JPEG and WebP keep their bytes; anything else (HEIC) becomes JPEG, which the board accepts. */
private suspend fun readScreenshot(context: Context, uri: Uri): FeedbackScreenshot? = withContext(Dispatchers.IO) {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return@withContext null
    val type = context.contentResolver.getType(uri)
    if (type in FeedbackScreenshot.TYPES) return@withContext FeedbackScreenshot(bytes, type!!)
    val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@withContext null
    val jpeg = ByteArrayOutputStream().also { bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    FeedbackScreenshot(jpeg, "image/jpeg")
}

/** A submitted post, for the shell's confirmation; [url] is its page when the board gives one. */
data class FeedbackSubmitted(val url: String?)

/** "Thanks for the feedback", with View when the post has a page; through the signed-in portal when the server offers it. */
@Composable
fun FeedbackNoticeHost(modifier: Modifier = Modifier) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val submitted by container.feedbackSubmitted.collectAsStateWithLifecycle()
    val host = remember { SnackbarHostState() }
    val thanks = t("feedback.submitted") + "\n" + t("feedback.submittedDescription")
    val view = t("feedback.viewPost")
    LaunchedEffect(submitted) {
        val post = submitted ?: return@LaunchedEffect
        container.feedbackSubmitted.value = null
        val result = host.showSnackbar(thanks, actionLabel = post.url?.let { view }, duration = SnackbarDuration.Long)
        val url = post.url ?: return@LaunchedEffect
        if (result != SnackbarResult.ActionPerformed) return@LaunchedEffect
        val target = if (container.feedbackPortal) runCatching { FeedbackService(container.api).portalLogin(url) }.getOrDefault(url) else url
        openInAppBrowser(context, target)
    }
    SnackbarHost(host, modifier)
}
