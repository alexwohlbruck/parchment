package app.parchment.components.library.collections

import android.annotation.SuppressLint
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.components.ui.t
import app.parchment.lib.color.ThemeColor
import app.parchment.lib.color.shade
import app.parchment.lib.icons.LucideNames

/** What the picker sets: a glyph from a pack, and a theme colour. */
data class IconChoice(val icon: String, val iconPack: String, val color: String)

/**
 * The web's `IconPicker`: Lucide and Maki tabs with a search, over a row of the theme colours. [lucideOnly] is the
 * plain Lucide picker layer groups use, with neither the colours nor the Maki tab.
 */
@Composable
fun IconPicker(value: IconChoice, onChange: (IconChoice) -> Unit, modifier: Modifier = Modifier, lucideOnly: Boolean = false) {
    val context = LocalContext.current
    var tab by remember { mutableStateOf(if (value.iconPack == "maki") 1 else 0) }
    val query = rememberTextFieldState()
    val lucide = remember { context.assets.open("lucide-names.json").bufferedReader().use { LucideNames.parse(it.readText()) }.names }
    val maki = remember { makiNames() }
    Column(modifier.fillMaxSize()) {
        if (!lucideOnly) ThemeColorRow(value.color, { onChange(value.copy(color = it)) })
        if (!lucideOnly) PrimaryTabRow(selectedTabIndex = tab) {
            Tab(tab == 0, onClick = { tab = 0 }, text = { Text(t("iconPicker.tabs.lucide")) })
            Tab(tab == 1, onClick = { tab = 1 }, text = { Text(t("iconPicker.tabs.maki")) })
        }
        OutlinedTextField(
            state = query,
            placeholder = { Text(t("general.search")) },
            leadingIcon = { Icon(painterResource(R.drawable.ic_search), contentDescription = null) },
            lineLimits = androidx.compose.foundation.text.input.TextFieldLineLimits.SingleLine,
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        )
        val term = query.text.toString().trim().lowercase()
        val pack = if (tab == 1) "maki" else "lucide"
        val names = (if (tab == 1) maki else lucide).filter { term.isEmpty() || it.lowercase().contains(term) }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(48.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(names, key = { it }) { name ->
                val selected = name == value.icon && pack == value.iconPack
                Box(
                    Modifier
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { onChange(value.copy(icon = name, iconPack = pack)) }
                        .semantics { contentDescription = name },
                    contentAlignment = Alignment.Center,
                ) {
                    ItemIcon(
                        name,
                        iconPack = if (tab == 1) IconPack.Maki else IconPack.Lucide,
                        color = if (selected) ThemeColor.parse(value.color) else ThemeColor.Ink,
                        size = ItemIconSize.Md,
                        variant = if (selected) ItemIconVariant.Solid else ItemIconVariant.Ghost,
                    )
                }
            }
        }
    }
}

/** The theme colours as a scrolling row of swatches, the chosen one ticked. */
@Composable
fun ThemeColorRow(selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    LazyRow(
        modifier,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(PICKER_COLORS) { color ->
            val chosen = color.id == selected
            Box(
                Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color(color.hue!!.shade(500)))
                    .then(if (chosen) Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, CircleShape) else Modifier)
                    .clickable { onSelect(color.id) }
                    .semantics { contentDescription = color.id },
                contentAlignment = Alignment.Center,
            ) {
                if (chosen) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(18.dp))
            }
        }
    }
}

private val PICKER_COLORS = ThemeColor.entries.filter { it != ThemeColor.Primary }

@SuppressLint("DiscouragedApi")
private fun makiNames(): List<String> =
    R.drawable::class.java.fields.map { it.name }.filter { it.startsWith("maki_") }.map { it.removePrefix("maki_").replace('_', '-') }.sorted()
