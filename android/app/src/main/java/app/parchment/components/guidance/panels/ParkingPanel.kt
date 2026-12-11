package app.parchment.components.guidance.panels

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.IconPack
import app.parchment.components.ui.ItemIcon
import app.parchment.components.ui.ItemIconShape
import app.parchment.components.ui.ItemIconSize
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.ParkedVehicle
import app.parchment.lib.guidance.ParkingDestination
import app.parchment.lib.guidance.ParkingOption
import app.parchment.lib.guidance.isBikeParking
import app.parchment.lib.guidance.parkingDetail
import app.parchment.lib.guidance.parkingOfferTitle
import app.parchment.lib.guidance.parkingTitle
import app.parchment.lib.guidance.parkingWalkMinutes
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.place.colorFor
import app.parchment.styles.LocalDarkTheme
import app.parchment.types.Coordinates
import kotlinx.coroutines.launch

private const val PLACEHOLDER_ROWS = 3

/** The panel lists, as tall as half the screen before they scroll. */
@Composable
internal fun panelListHeight() = (LocalConfiguration.current.screenHeightDp * 0.5f).dp

/**
 * `ParkingPanel.vue` on `PickList.vue`: public spots near the end of the ride, shortest walk first, also drawn on the map.
 * Picking one ends the ride there and walks the rest.
 */
@Composable
fun ParkingPanel(
    parking: ParkingSearch,
    destination: ParkingDestination?,
    onFound: (List<Coordinates>) -> Unit,
    onRelease: () -> Unit,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    var failedToPark by remember { mutableStateOf(false) }
    val target = remember { destination }
    LaunchedEffect(target) {
        target ?: return@LaunchedEffect
        parking.find(target)
        if (parking.options.isNotEmpty()) onFound(parking.options.map { it.location })
    }
    DisposableEffect(Unit) { onDispose(onRelease) }

    fun pick(option: ParkingOption) {
        if (parking.parking != null) return
        failedToPark = false
        scope.launch {
            if (parking.park(option, parkingTitle(option, t), target)) onDone() else failedToPark = true
        }
    }
    GuidanceResultMarkers(parking.places) { id -> parking.options.firstOrNull { it.id == id }?.let(::pick) }

    Column(Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
        GuidancePanelHeader(t("guidance.menu.parking"), onBack)
        if (failedToPark) PanelError(t("guidance.parking.failed"))
        when {
            parking.loading && parking.options.isEmpty() -> repeat(PLACEHOLDER_ROWS) { PlaceholderRow() }
            parking.options.isEmpty() -> PanelMessage(
                if (parking.failed) "TriangleAlert" else "SquareParking",
                t(if (parking.failed) "guidance.parking.unavailable" else "guidance.parking.${(target?.vehicle ?: ParkedVehicle.Car).id}.empty"),
            )
            else -> LazyColumn(Modifier.heightIn(max = panelListHeight())) {
                items(parking.options, key = { it.id }) { option -> ParkingRow(option, parking.parking, onClick = { pick(option) }) }
            }
        }
    }
}

@Composable
private fun ParkingRow(option: ParkingOption, parkingAt: String?, onClick: () -> Unit) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    val palette by LocalAppContainer.current.categoryPaletteStore.palette.collectAsStateWithLifecycle()
    val busy = parkingAt != null
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).alpha(if (busy && parkingAt != option.id) 0.5f else 1f)
            .clickable(enabled = !busy, onClick = onClick).padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        ItemIcon(
            icon = if (isBikeParking(option.kind)) "bicycle" else "parking",
            iconPack = IconPack.Maki,
            customColor = palette.colorFor(option.category, LocalDarkTheme.current),
            size = ItemIconSize.Sm,
            shape = ItemIconShape.Circle,
        )
        Column(Modifier.weight(1f)) {
            Text(parkingTitle(option, t), style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            parkingDetail(option, t)?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (parkingAt == option.id) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        } else {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    t("guidance.pick.minutes", mapOf("n" to parkingWalkMinutes(option).toString())),
                    style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                )
                Text(t("guidance.pick.walk"), style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
            }
        }
    }
}

/** A row's shape while the spots load: the round icon and two lines. */
@Composable
private fun PlaceholderRow() {
    val fill = MaterialTheme.colorScheme.surfaceContainerHighest
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Box(Modifier.size(32.dp).background(fill, CircleShape))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.width(150.dp).height(12.dp).background(fill, CircleShape))
            Box(Modifier.width(90.dp).height(10.dp).background(fill, CircleShape))
        }
    }
}

/** Nothing to list: why, under an icon. */
@Composable
internal fun PanelMessage(icon: String, text: String) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LucideIcon(icon, 28.dp, tint = color)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color)
    }
}

/** What went wrong with the last tap, under the panel's title. */
@Composable
internal fun PanelError(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp))
}

/** `ParkingOffer.vue`: parking suggested as the ride nears its end, with Find and close. */
@Composable
fun ParkingOfferCard(destination: ParkingDestination, onFind: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    ElevatedCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Surface(shape = CircleShape, color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, modifier = Modifier.size(36.dp)) {
                Box(contentAlignment = Alignment.Center) { LucideIcon(if (destination.vehicle == ParkedVehicle.Bike) "Bike" else "SquareParking", 20.dp) }
            }
            Spacer(Modifier.width(12.dp))
            Text(parkingOfferTitle(destination, t), style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(8.dp))
            Button(onClick = onFind, modifier = Modifier.heightIn(min = 40.dp)) { Text(t("guidance.parking.find")) }
            val close = t("guidance.parking.dismiss")
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).semantics { contentDescription = close }) { LucideIcon("X", 18.dp) }
        }
    }
}
