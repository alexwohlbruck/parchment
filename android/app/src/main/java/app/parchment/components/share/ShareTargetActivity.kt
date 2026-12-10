package app.parchment.components.share

import androidx.compose.foundation.layout.offset
import app.parchment.stores.library.UpdateResult
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.AppContainer
import app.parchment.MainActivity
import app.parchment.ParchmentApp
import app.parchment.components.library.CollectionItemIcon
import app.parchment.components.shell.AppThemed
import app.parchment.components.ui.CompactListRow
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.t
import app.parchment.lib.library.collectionIcon
import app.parchment.lib.place.formatAddress
import app.parchment.lib.router.RoutePath
import app.parchment.lib.search.getSearchResultName
import app.parchment.router.Route
import app.parchment.services.platform.PlatformShortcuts
import app.parchment.services.platform.SharedItem
import app.parchment.types.Collection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * *Save to Parchment* in the share sheet (23f): a sheet over the sending app with the place that was shared, the
 * collections to file it in, and Save. Saving commits at once through the Library; Open in Parchment shows it instead.
 */
class ShareTargetActivity : ComponentActivity() {
    private val container get() = (application as ParchmentApp).container

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val text = sharedText(intent)
        val preselected = intent.getStringExtra(Intent.EXTRA_SHORTCUT_ID)?.let(PlatformShortcuts::collectionOfShareShortcut)
        setContent {
            AppThemed(container) {
                ShareSheet(text, preselected, onOpen = ::openInApp, onDone = ::finish)
            }
        }
    }

    private fun sharedText(intent: Intent): String {
        intent.getStringExtra(Intent.EXTRA_TEXT)?.let { return it }
        @Suppress("DEPRECATION")
        val stream = intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) ?: return ""
        return runCatching { contentResolver.openInputStream(stream)?.use { it.readBytes().decodeToString() } }.getOrNull().orEmpty()
    }

    private fun openInApp(route: Route) {
        startActivity(
            Intent(this, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
                .putExtra(MainActivity.EXTRA_OPEN_PATH, RoutePath.format(route))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        )
        finish()
    }
}

private sealed interface SheetState {
    data object Loading : SheetState
    data object SignedOut : SheetState
    data class Ready(val item: SharedItem) : SheetState
    data object Saved : SheetState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShareSheet(text: String, preselected: String?, onOpen: (Route) -> Unit, onDone: () -> Unit) {
    val container = (LocalContext.current.applicationContext as ParchmentApp).container
    val signedIn by container.authStore.signedIn.collectAsStateWithLifecycle()
    val collections by container.collectionsStore.collections.collectAsStateWithLifecycle()
    val lastSaved by container.collectionsStore.lastSavedId.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<SheetState>(SheetState.Loading) }
    var chosen by remember { mutableStateOf(preselected) }
    var saving by remember { mutableStateOf(false) }
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(text, signedIn) {
        state = if (!signedIn) SheetState.SignedOut else SheetState.Ready(container.sharedPlaces.resolve(text))
    }
    val usable = collections.filter { !it.locked }
    val selected = chosen?.let { id -> usable.firstOrNull { it.id == id } } ?: usable.firstOrNull { it.id == lastSaved } ?: usable.firstOrNull()

    ModalBottomSheet(onDismissRequest = onDone, sheetState = sheet) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(t("platform.share.title"), style = MaterialTheme.typography.titleLarge)
            when (val s = state) {
                SheetState.Loading -> Box(Modifier.fillMaxWidth().heightIn(min = 120.dp), contentAlignment = Alignment.Center) { LoadingIndicator() }
                SheetState.SignedOut -> Message(t("platform.share.signIn")) { TextButton(onClick = { onOpen(Route.Signin) }) { Text(t("platform.share.open")) } }
                SheetState.Saved -> Message(t("platform.share.saved"))
                is SheetState.Ready -> when (val item = s.item) {
                    is SharedItem.NotAPlace -> Message(t("platform.share.notAPlace")) {
                        item.route?.let { route -> TextButton(onClick = { onOpen(route) }) { Text(t("platform.share.open")) } }
                    }
                    is SharedItem.Found -> {
                        Column {
                            Text(getSearchResultName(item.place), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            formatAddress(item.place).takeIf { it.isNotEmpty() }?.let {
                                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        if (usable.isNotEmpty()) {
                            Text(t("platform.share.saveTo"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                                items(usable, key = { it.id }) { collection ->
                                    CollectionRow(collection, container.collectionsStore.displayName(collection), collection.id == selected?.id) { chosen = collection.id }
                                }
                            }
                        }
                        Button(
                            onClick = {
                                saving = true
                                scope.launch {
                                    if (save(container, item, selected)) {
                                        state = SheetState.Saved
                                        delay(SAVED_LINGER_MS)
                                        sheet.hide()
                                        onDone()
                                    }
                                    saving = false
                                }
                            },
                            enabled = !saving,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(t("platform.share.save")) }
                        TextButton(onClick = { onOpen(item.route) }, modifier = Modifier.fillMaxWidth()) { Text(t("platform.share.open")) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Message(text: String, action: @Composable () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().heightIn(min = 96.dp), verticalArrangement = Arrangement.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        // A text button's own padding would indent its label past the text above.
        Box(Modifier.offset(x = (-12).dp)) { action() }
    }
}

@Composable
private fun CollectionRow(collection: Collection, name: String, selected: Boolean, onClick: () -> Unit) {
    CompactListRow(
        headline = { Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leading = { CollectionItemIcon(collectionIcon(collection), size = ItemIconSize.Sm) },
        trailing = { RadioButton(selected = selected, onClick = null) },
        onClick = onClick,
        startPadding = 0.dp,
    )
}

/** Files the place in [collection], or as a saved place with none; true once it's saved. */
private suspend fun save(container: AppContainer, item: SharedItem.Found, collection: Collection?): Boolean {
    val saved = container.savedPlaces
    val fields = saved.placeFields(item.place) ?: return false
    if (collection?.isPrivate == true) return saved.saveToPrivateCollection(collection, fields) != null
    val ids = listOfNotNull(collection?.id)
    val existing = saved.bookmarkFor(fields.externalIds)
    if (existing == null) return saved.createBookmark(fields, ids) != null
    if (collection == null || collection.id in existing.collectionIds.orEmpty()) return true
    return saved.toggleMembership(existing, collection.id) !is UpdateResult.Failed
}

private const val SAVED_LINGER_MS = 700L
