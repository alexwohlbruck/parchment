package app.parchment.views.debug

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.ItemIconVariant
import app.parchment.lib.color.ThemeColor

/** Debug-only gallery of every `ItemIcon` state, for the spec's screenshots. */
@Composable
fun ItemIconGallery() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Item icons", style = MaterialTheme.typography.headlineSmall)
            GalleryRow("Solid") {
                ThemeColor.entries.forEach { ItemIcon("Bookmark", color = it) }
            }
            GalleryRow("Ghost") {
                ThemeColor.entries.forEach { ItemIcon("BookmarkIcon", color = it, variant = ItemIconVariant.Ghost) }
            }
            GalleryRow("Sizes") {
                ItemIconSize.entries.forEach { ItemIcon("TrainFront", size = it) }
            }
            GalleryRow("Maki") {
                listOf("bus", "restaurant", "park", "marker").forEach {
                    ItemIcon(it, iconPack = IconPack.Maki, color = ThemeColor.Forest)
                }
            }
            GalleryRow("Custom colour") {
                ItemIcon("MapPin", customColor = "#2a9d8f")
                ItemIcon("MapPin", customColor = "#2a9d8f", variant = ItemIconVariant.Ghost)
            }
            GalleryRow("Circle, plain, unknown") {
                ItemIcon("LucideStar", color = ThemeColor.Amber, shape = ItemIconShape.Circle)
                ItemIcon("Filter", plain = true)
                ItemIcon("NotAnIcon")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GalleryRow(label: String, icons: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) { icons() }
    }
}
