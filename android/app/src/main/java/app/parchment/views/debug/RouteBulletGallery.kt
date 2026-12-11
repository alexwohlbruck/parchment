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
import app.parchment.components.transit.bullets.BulletSize
import app.parchment.components.transit.bullets.RouteBullet
import app.parchment.lib.transit.BulletShape

/** Each shape's sample line: label and colour, so compact, pill and glyph colours all show. */
private val SAMPLES = listOf("7" to "B933AD", "Q" to "FCCC0A", "Blue" to "0067B1", "12" to "00933C", "Gold" to "CBA052")

/** Debug-only gallery of every bullet shape at every size, compact and pill, for 15's screenshots. */
@Composable
fun RouteBulletGallery() {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Route bullets", style = MaterialTheme.typography.headlineSmall)
            BulletShape.entries.forEach { shape -> ShapeRow(shape) }
            ShapeRow(null, "No colour, explicit text colour")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShapeRow(shape: BulletShape?, title: String = shape?.id.orEmpty()) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), itemVerticalAlignment = Alignment.CenterVertically) {
            BulletSize.entries.forEach { size ->
                if (shape == null) {
                    RouteBullet("N", null, null, size = size)
                    RouteBullet("A", "0039A6", "FCCC0A", size = size)
                } else {
                    SAMPLES.forEach { (label, color) -> RouteBullet(label, color, null, size = size, shape = shape.id) }
                }
            }
        }
    }
}
