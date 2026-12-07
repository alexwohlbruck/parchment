package app.parchment.components.transit.routes

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenu
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.place.card.cssColor
import app.parchment.components.sheet.SheetHeaderControls
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.StationRouteBullet
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.getSegmentIcon
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.transit.RouteTypeValue
import app.parchment.lib.transit.getRouteTypeKey
import app.parchment.lib.transit.routeHex
import app.parchment.types.Coordinates
import app.parchment.types.RouteDetail
import app.parchment.types.TransitRoute

/** Labels longer than this switch the segmented direction row for a menu, as two would no longer fit side by side. */
private const val SEGMENT_LABEL_MAX = 16

/** The line's name as riders know it: its long name, else its short one. */
val RouteDetail.displayName: String get() = routeLongName?.ifEmpty { null } ?: routeShortName?.ifEmpty { null } ?: routeId

/** The line as a bullet resolves it. */
val RouteDetail.asTransitRoute: TransitRoute get() = TransitRoute(routeId, routeShortName, routeLongName, routeColor, routeTextColor, routeType)

/**
 * The line page's pinned header, as Google Maps heads a transit line: the `lg` bullet, the name in `titleLarge` with
 * the direction or operator under it, the sheet's controls, then the direction switcher and the followed run.
 */
@Composable
fun LineHeader(
    line: RouteDetail,
    bulletAt: Coordinates?,
    directions: List<String>,
    active: String?,
    onDirection: (String) -> Unit,
    following: Boolean,
    destination: String?,
    onStopFollowing: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val subtitle = if (directions.size <= 1) active ?: line.agencyName?.ifEmpty { null } else line.agencyName?.ifEmpty { null }
    Column(modifier.fillMaxWidth().padding(bottom = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            StationRouteBullet(line.asTransitRoute, bulletAt, size = BulletSize.Lg)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(
                    line.displayName,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                subtitle?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
            SheetHeaderControls()
        }
        if (directions.size > 1) DirectionSwitcher(directions, active, onDirection, Modifier.padding(horizontal = 16.dp))
        AnimatedVisibility(following, enter = fadeIn() + expandVertically(), exit = fadeOut() + shrinkVertically()) {
            FollowedRun(line, destination, onStopFollowing, Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** Segmented buttons while both labels fit side by side, else a menu naming the shown direction. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DirectionSwitcher(directions: List<String>, active: String?, onDirection: (String) -> Unit, modifier: Modifier = Modifier) {
    if (directions.all { it.length <= SEGMENT_LABEL_MAX }) {
        SingleChoiceSegmentedButtonRow(modifier.fillMaxWidth()) {
            directions.forEachIndexed { i, direction ->
                SegmentedButton(
                    selected = direction == active,
                    onClick = { onDirection(direction) },
                    shape = SegmentedButtonDefaults.itemShape(i, directions.size),
                    label = { Text(direction, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        }
        return
    }
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(expanded, onExpandedChange = { expanded = it }, modifier = modifier) {
        Row(
            Modifier
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
                .padding(start = 16.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(painterResource(R.drawable.ic_swap_vert), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Text(
                active.orEmpty(),
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(start = 12.dp),
            )
            ExposedDropdownMenuDefaults.TrailingIcon(expanded)
        }
        ExposedDropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            directions.forEach { direction ->
                DropdownMenuItem(
                    text = { Text(direction, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    onClick = {
                        expanded = false
                        onDirection(direction)
                    },
                    contentPadding = ExposedDropdownMenuDefaults.ItemContentPadding,
                )
            }
        }
    }
}

/** The run being followed, by where it's headed, with a way to stop following it. */
@Composable
private fun FollowedRun(line: RouteDetail, destination: String?, onStop: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val label = destination?.ifEmpty { null }?.let { t("place.transit.followedRun", mapOf("destination" to it)) }
        ?: t("place.transit.followedRunUnknown", mapOf("type" to t.plural("place.transit.vehicleType.${getRouteTypeKey(line.routeType?.let(RouteTypeValue::Gtfs))}", 1)))
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(12.dp))
            .padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RouteVehicleDot(line.routeType, line.routeColor, line.routeTextColor, 24.dp)
        Text(label, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 12.dp))
        IconButton(onClick = onStop) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = t("place.transit.stopFollowing"), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** `RouteVehicleDot.vue`: the line's colour in a white ring, with its vehicle. */
@Composable
fun RouteVehicleDot(routeType: Int?, color: String?, textColor: String?, size: Dp, modifier: Modifier = Modifier) {
    val fill = color?.ifEmpty { null }?.let { cssColor(routeHex(it)) } ?: MaterialTheme.colorScheme.onSurface
    val ink = textColor?.ifEmpty { null }?.let { cssColor(routeHex(it)) } ?: MaterialTheme.colorScheme.surface
    Box(
        modifier.size(size).background(fill, CircleShape).border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        LucideIcon(getSegmentIcon("transit", getRouteTypeKey(routeType?.let(RouteTypeValue::Gtfs))), size * 0.5f, tint = ink)
    }
}
