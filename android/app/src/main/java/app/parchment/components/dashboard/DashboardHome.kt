package app.parchment.components.dashboard

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.SectionHeader
import app.parchment.lib.color.ThemeColor

val DASHBOARD_INSET = 12.dp
val SEARCH_HEIGHT = 48.dp

private data class LibraryTile(@StringRes val title: Int, @DrawableRes val icon: Int, val color: ThemeColor)

private val libraryTiles = listOf(
    LibraryTile(R.string.library_collections, R.drawable.ic_folder, ThemeColor.Cobalt),
    LibraryTile(R.string.library_routes, R.drawable.ic_route, ThemeColor.Forest),
    LibraryTile(R.string.library_layers, R.drawable.ic_layers, ThemeColor.Coral),
    LibraryTile(R.string.library_canvases, R.drawable.ic_map, ThemeColor.Iris),
)

/** The home sheet's content: the search row, then the library and recents below it. */
@Composable
fun DashboardHome(
    scrollState: ScrollState,
    bodyAlpha: () -> Float,
    onSearchFocus: () -> Unit,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        SearchRow(onSearchFocus, onAccountClick, Modifier.padding(DASHBOARD_INSET))
        Column(
            modifier = Modifier
                .weight(1f)
                .graphicsLayer { alpha = bodyAlpha() }
                .verticalScroll(scrollState)
                .padding(horizontal = DASHBOARD_INSET)
                .padding(top = 12.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            Library()
            Recents()
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.navigationBars))
        }
    }
}

@Composable
private fun SearchRow(onSearchFocus: () -> Unit, onAccountClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.fillMaxWidth().height(SEARCH_HEIGHT),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        SearchField(onSearchFocus, Modifier.weight(1f))
        IconButton(onClick = onAccountClick, modifier = Modifier.size(SEARCH_HEIGHT)) {
            Icon(
                painterResource(R.drawable.ic_account_circle),
                contentDescription = stringResource(R.string.account_and_settings),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(SEARCH_HEIGHT),
            )
        }
    }
}

/** The search bar's field at the sheet's compact 48dp height; the stock input field is fixed at 56dp. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchField(onFocus: () -> Unit, modifier: Modifier = Modifier) {
    val query = rememberTextFieldState()
    val colors = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(color = colors.onSurface)
    Surface(
        shape = SearchBarDefaults.inputFieldShape,
        color = SearchBarDefaults.colors().containerColor,
        modifier = modifier.fillMaxHeight(),
    ) {
        BasicTextField(
            state = query,
            textStyle = textStyle,
            cursorBrush = SolidColor(colors.primary),
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier.fillMaxSize().onFocusChanged { if (it.isFocused) onFocus() },
            decorator = { field ->
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(painterResource(R.drawable.ic_search), contentDescription = null, tint = colors.onSurfaceVariant)
                    Box(Modifier.weight(1f)) {
                        if (query.text.isEmpty()) {
                            Text(stringResource(R.string.search_placeholder), style = textStyle, color = colors.onSurfaceVariant)
                        }
                        field()
                    }
                }
            },
        )
    }
}

@Composable
private fun Library() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.library_title))
        libraryTiles.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                row.forEach { LibraryCard(it, Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun LibraryCard(tile: LibraryTile, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ItemIcon(tile.icon, tile.color)
            Text(stringResource(tile.title), style = MaterialTheme.typography.titleSmall)
        }
    }
}

@Composable
private fun Recents() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(stringResource(R.string.recents_title))
        // Recent places will lead with their POI icon from the shared Maki/Lucide set.
        Text(
            stringResource(R.string.recents_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
