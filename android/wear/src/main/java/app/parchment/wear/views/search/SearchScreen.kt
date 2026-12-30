package app.parchment.wear.views.search

import android.app.RemoteInput
import android.content.Intent
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Fastfood
import androidx.compose.material.icons.filled.Hotel
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.LocalParking
import androidx.compose.material.icons.filled.LocalPharmacy
import androidx.compose.material.icons.filled.LocalGasStation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Restaurant
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ShoppingCart
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.TransformationSpec
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.input.RemoteInputIntentHelper
import androidx.wear.input.wearableExtender
import androidx.compose.material.icons.filled.Hiking
import app.parchment.lib.place.COMMON_CATEGORIES
import app.parchment.lib.units.formatDistance
import app.parchment.lib.watch.WatchPlace
import app.parchment.lib.watch.WatchRecent
import app.parchment.wear.R
import app.parchment.wear.components.Header
import app.parchment.wear.components.ListText
import app.parchment.wear.components.t
import app.parchment.wear.components.buttonPadding
import app.parchment.wear.lib.search.SearchRow
import app.parchment.wear.lib.search.recentPlace
import app.parchment.wear.lib.search.resultDetail

private const val QUERY = "query"
/** The first eight of the phone's browse shortcuts (12b, 31o). */
private const val QUICK_CATEGORIES = 8
/** Trails (31n), after the phone's first eight. */
private const val TRAILS_PRESET = "group/trails"

/** Search (31e): the system's voice and keyboard input at once, over the recents and eight quick categories. */
@Composable
fun SearchScreen(model: SearchViewModel, recents: List<WatchRecent>, watchRecentsOnly: Boolean, metric: Boolean, openPlace: (WatchPlace) -> Unit) {
    val ui by model.ui.collectAsStateWithLifecycle()
    val label = stringResource(R.string.general__search)
    val input = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        result.data?.let(RemoteInput::getResultsFromIntent)?.getCharSequence(QUERY)?.toString()?.let(model::search)
    }
    fun ask() = input.launch(searchInputIntent(label))
    var asked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (!asked) {
            asked = true
            ask()
        }
    }
    val state = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    ScreenScaffold(scrollState = state) { padding ->
        TransformingLazyColumn(state = state, contentPadding = padding) {
            item {
                Button(
                    onClick = ::ask,
                    modifier = Modifier.fillMaxWidth().buttonPadding(this).transformedHeight(this, spec),
                    icon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    transformation = SurfaceTransformation(spec),
                    label = { Text((ui as? SearchUi.Results)?.title ?: (ui as? SearchUi.Loading)?.title ?: label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
            when (val current = ui) {
                is SearchUi.Loading -> item { CircularProgressIndicator(Modifier.size(32.dp).transformedHeight(this, spec)) }
                is SearchUi.Results -> {
                    if (current.rows.isEmpty()) item { ListText(stringResource(R.string.palette__commands__search__noResults), spec) }
                    current.rows.forEach { row ->
                        item {
                            ResultButton(row, resultDetail(row, current.here) { formatDistance(it, metric) }, spec) {
                                model.opened(row)
                                openPlace(row.place)
                            }
                        }
                    }
                }
                SearchUi.Offline, SearchUi.Idle -> {
                    if (ui == SearchUi.Offline) item { ListText(stringResource(R.string.watch__offline__search), spec, small = true) }
                    if (recents.isNotEmpty()) item { Header(stringResource(if (watchRecentsOnly) R.string.watch__recents__onWatch else R.string.general__recents), spec) }
                    recents.forEach { recent ->
                        item { RecentButton(recent, spec) { recentPlace(recent)?.let(openPlace) ?: model.search(recent.query ?: recent.title) } }
                    }
                    if (ui == SearchUi.Idle) {
                        COMMON_CATEGORIES.take(QUICK_CATEGORIES).forEach { category ->
                            item {
                                val title = t(category.labelKey)
                                Button(
                                    onClick = { model.category(category.id, title) },
                                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                                    icon = { Icon(categoryIcon(category.label), contentDescription = null) },
                                    colors = ButtonDefaults.filledTonalButtonColors(),
                                    transformation = SurfaceTransformation(spec),
                                    label = { Text(title) },
                                )
                            }
                        }
                        item {
                            val title = stringResource(R.string.search__categories__trails)
                            Button(
                                onClick = { model.category(TRAILS_PRESET, title) },
                                modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
                                icon = { Icon(Icons.Filled.Hiking, contentDescription = null) },
                                colors = ButtonDefaults.filledTonalButtonColors(),
                                transformation = SurfaceTransformation(spec),
                                label = { Text(title) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun categoryIcon(label: String): ImageVector = when (label) {
    "restaurants" -> Icons.Filled.Restaurant
    "coffee" -> Icons.Filled.LocalCafe
    "gas" -> Icons.Filled.LocalGasStation
    "groceries" -> Icons.Filled.ShoppingCart
    "fastFood" -> Icons.Filled.Fastfood
    "parking" -> Icons.Filled.LocalParking
    "pharmacy" -> Icons.Filled.LocalPharmacy
    "hotels" -> Icons.Filled.Hotel
    else -> Icons.Filled.Place
}

/** The system input sheet: voice first, the keyboard a tap away, a Search action. */
private fun searchInputIntent(label: String): Intent {
    val remote = RemoteInput.Builder(QUERY).setLabel(label).wearableExtender {
        setEmojisAllowed(false)
        setInputActionType(EditorInfo.IME_ACTION_SEARCH)
    }.build()
    return RemoteInputIntentHelper.createActionRemoteInputIntent().also { RemoteInputIntentHelper.putRemoteInputsExtra(it, listOf(remote)) }
}

@Composable
private fun TransformingLazyColumnItemScope.ResultButton(row: SearchRow, detail: String?, spec: TransformationSpec, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(Icons.Filled.Place, contentDescription = null) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = detail?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(row.name, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}

@Composable
private fun TransformingLazyColumnItemScope.RecentButton(recent: WatchRecent, spec: TransformationSpec, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
        icon = { Icon(if (recent.kind == "place") Icons.Filled.Place else Icons.Filled.History, contentDescription = null) },
        colors = ButtonDefaults.filledTonalButtonColors(),
        transformation = SurfaceTransformation(spec),
        secondaryLabel = recent.subtitle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
        label = { Text(recent.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
    )
}
