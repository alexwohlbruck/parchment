package app.parchment.components.directions.trip

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.components.directions.cssColor
import app.parchment.components.ui.rememberChevronRotation
import app.parchment.lib.directions.PROFILE_TABS
import app.parchment.lib.directions.RouteProfileType
import app.parchment.lib.directions.StripSegment
import app.parchment.lib.directions.canColorBy
import app.parchment.lib.directions.profileStats
import app.parchment.lib.directions.profileSummary
import app.parchment.lib.directions.tripProfiles
import app.parchment.lib.i18n.rememberTranslate
import androidx.compose.ui.draw.rotate

/**
 * The web's `TripColorBySelect`: "Color by **Travel mode**" as a text button opening a menu of Travel mode and each profile
 * some leg supports; hidden when none does. M3: [Menus](https://m3.material.io/components/menus/overview).
 */
@Composable
fun TripColorBySelect(segments: List<StripSegment>, colorBy: RouteProfileType?, onColorBy: (RouteProfileType?) -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val options = remember(segments) { tripProfiles(segments).map { id -> PROFILE_TABS.first { it.id == id } } }
    if (options.isEmpty()) return
    var open by remember { mutableStateOf(false) }
    val current = options.firstOrNull { it.id == colorBy }?.let { t(it.labelKey) } ?: t("directions.colorBy.mode")
    Box(modifier) {
        TextButton(onClick = { open = true }, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) { append(t("directions.colorBy.label") + " ") }
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)) { append(current) }
                },
                style = MaterialTheme.typography.labelMedium,
            )
            Icon(
                painterResource(R.drawable.ic_expand_more),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 2.dp).size(16.dp).rotate(rememberChevronRotation(open)),
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            (listOf(null to t("directions.colorBy.mode")) + options.map { it.id to t(it.labelKey) }).forEach { (id, label) ->
                val selected = id == colorBy
                DropdownMenuItem(
                    text = { Text(label) },
                    trailingIcon = if (selected) ({ Icon(painterResource(R.drawable.ic_check), contentDescription = null) }) else null,
                    onClick = {
                        open = false
                        onColorBy(id)
                    },
                    modifier = Modifier.semantics {
                        role = Role.RadioButton
                        this.selected = selected
                    },
                )
            }
        }
    }
}

/** The web's `TripColorLegend`: a one-line summary, then a dot and "NN% label" per category. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TripColorLegend(segments: List<StripSegment>, colorBy: RouteProfileType?, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val profile = colorBy ?: return
    val stats = remember(segments, profile) { profileStats(segments.filter { canColorBy(it, profile) }.flatMap { it.edgeSegments }, profile) }
    val summary = profileSummary(stats, profile, t)
    if (summary.isEmpty() && stats.isEmpty()) return
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (summary.isNotEmpty()) Text(summary, style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            stats.forEach { stat ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(6.dp).background(cssColor(stat.color), CircleShape))
                    Text(
                        "${stat.percentage}% ${t(stat.labelKey).lowercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
