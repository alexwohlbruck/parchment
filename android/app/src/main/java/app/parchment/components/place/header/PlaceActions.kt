package app.parchment.components.place.header

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedIconButton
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
import androidx.compose.ui.unit.dp
import app.parchment.R

private val OSM_ELEMENT = Regex("^(node|way|relation)/(\\d+)$")

/** The OSM element a place can be edited as, `type to id`, when it is one. */
fun editableElement(osmId: String?): Pair<String, String>? =
    osmId?.let(OSM_ELEMENT::find)?.destructured?.let { (type, id) -> type to id }

/**
 * The web's `PlaceActions`: Directions filling the row, then Share and More. [shareUrl] and [shareTitle]
 * go to the system share sheet; [onEdit] is null for a place that isn't an OSM element.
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
) {
    val context = LocalContext.current
    var menuOpen by remember { mutableStateOf(false) }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = onDirections, enabled = canRoute, modifier = Modifier.weight(1f)) {
            Icon(painterResource(R.drawable.ic_directions), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.directions_directions))
        }
        OutlinedIconButton(onClick = {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, shareUrl)
                putExtra(Intent.EXTRA_TITLE, shareTitle)
            }
            context.startActivity(Intent.createChooser(send, shareTitle))
        }) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.general_share))
        }
        Box {
            OutlinedIconButton(onClick = { menuOpen = true }) {
                Icon(painterResource(R.drawable.ic_more_vert), contentDescription = stringResource(R.string.general_more))
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.directions_planRoute)) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_route), contentDescription = null) },
                    enabled = canRoute,
                    onClick = {
                        menuOpen = false
                        onPlanRoute()
                    },
                )
                if (onEdit != null) DropdownMenuItem(
                    text = { Text(stringResource(R.string.quickEdit_editPlace)) },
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
