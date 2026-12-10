package app.parchment.components.place.header

import app.parchment.components.ui.t
import android.content.Intent
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.ui.LucideIcon

private val OSM_ELEMENT = Regex("^(node|way|relation)/(\\d+)$")

/** The OSM element a place can be edited as, `type to id`, when it is one. */
fun editableElement(osmId: String?): Pair<String, String>? =
    osmId?.let(OSM_ELEMENT::find)?.destructured?.let { (type, id) -> type to id }

/** The Directions button's travel time: the mode's Lucide icon, null for all modes (the directions arrow), and the time. */
data class PlaceTravelTime(val icon: String?, val text: String)

/**
 * The place's actions as Google Maps' place sheet shows them: a scrolling row of pill buttons, Directions filled
 * and the rest tonal. Call, Website and Save appear when they apply; More holds Plan route, Ask about this place and
 * Suggest an edit.
 */
@Composable
fun PlaceActions(
    canRoute: Boolean,
    shareUrl: String,
    shareTitle: String,
    onDirections: () -> Unit,
    onPlanRoute: () -> Unit,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier,
    onCall: (() -> Unit)? = null,
    onWebsite: (() -> Unit)? = null,
    save: (@Composable () -> Unit)? = null,
    sideInset: Dp = 0.dp,
    travelTime: PlaceTravelTime? = null,
    onAsk: (() -> Unit)? = null,
    onAddToHome: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        modifier.horizontalScroll(rememberScrollState()).padding(horizontal = sideInset),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Button(onClick = onDirections, enabled = canRoute, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
            if (travelTime == null) {
                Label(R.drawable.ic_directions, R.string.directions__directions)
            } else {
                if (travelTime.icon == null) Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                else LucideIcon(travelTime.icon, ButtonDefaults.IconSize)
                Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                Text(travelTime.text)
            }
        }
        onCall?.let { FilledTonalButton(onClick = it, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) { Label(R.drawable.ic_call, R.string.palette__commands__place__call__name) } }
        onWebsite?.let { FilledTonalButton(onClick = it, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) { Label(R.drawable.ic_public, R.string.place__details__website) } }
        save?.invoke()
        FilledTonalButton(
            onClick = {
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, shareUrl)
                    putExtra(Intent.EXTRA_TITLE, shareTitle)
                }
                context.startActivity(Intent.createChooser(send, shareTitle))
            },
            contentPadding = ButtonDefaults.ButtonWithIconContentPadding,
        ) { Label(R.drawable.ic_share, R.string.general__share) }
        Box {
            FilledTonalIconButton(onClick = { menuOpen = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.general__more))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.directions__planRoute)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_route), contentDescription = null) },
                    enabled = canRoute,
                    onClick = {
                        menuOpen = false
                        onPlanRoute()
                    },
                )
                if (onAsk != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.ask__aboutPlace__action)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_contact_support), contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAsk()
                    },
                )
                if (onAddToHome != null) DropdownMenuItem(
                    text = { Text(t("platform.shortcuts.addToHome")) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_add), contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onAddToHome()
                    },
                )
                if (onEdit != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.quickEdit__editPlace)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                    onClick = {
                        menuOpen = false
                        onEdit()
                    },
                )
            }
        }
    }
}

@Composable
private fun RowScope.Label(icon: Int, label: Int) {
    Icon(painterResource(icon), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
    Text(stringResource(label))
}
