package app.parchment.components.guidance

import app.parchment.components.map.controls.MapControlMetrics
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.parchment.components.directions.ManeuverIcon
import app.parchment.components.map.controls.CompassNeedle
import app.parchment.components.guidance.panels.GuidanceMenuRow
import app.parchment.components.guidance.panels.GuidancePanelHeader
import app.parchment.components.map.controls.MapControlButton
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.ManeuverLook
import app.parchment.lib.guidance.BearingMode
import app.parchment.lib.guidance.CameraMode
import app.parchment.lib.guidance.Handoff
import app.parchment.lib.guidance.NavStep
import app.parchment.lib.guidance.SoundMode
import app.parchment.lib.guidance.SpeedDisplay
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.handoffText
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.time.formatDurationParts
import app.parchment.components.directions.DURATION_UNIT_KEYS

private val CAMERA_ICONS = mapOf(CameraMode.Follow3d to "Box", CameraMode.HeadingUp to "Navigation2")

private val SOUND_ICONS = mapOf(SoundMode.All to "Volume2", SoundMode.Alerts to "BellRing", SoundMode.Silent to "VolumeX")

/** Sound, Overview and the camera mode, stacked bottom-right (`GuidanceMapButtons`); [large] for the roomy dash. */
@Composable
fun GuidanceMapButtons(
    sound: SoundMode,
    following: Boolean,
    cameraMode: CameraMode,
    onSound: () -> Unit,
    onOverview: () -> Unit,
    onCamera: () -> Unit,
    modifier: Modifier = Modifier,
    large: Boolean = false,
) {
    val t = rememberTranslate()
    val size = if (large) 64.dp else MapControlMetrics.prominentSize
    val glyph = if (large) 28.dp else 24.dp
    Column(modifier, verticalArrangement = Arrangement.spacedBy(if (large) 16.dp else 12.dp)) {
        val soundLabel = t("guidance.sound.${sound.id}")
        MapControlButton(onSound, Modifier.semantics { contentDescription = soundLabel }, size) { LucideIcon(SOUND_ICONS.getValue(sound), glyph) }
        val overview = t("guidance.camera.overview")
        MapControlButton(onOverview, Modifier.semantics { contentDescription = overview }, size) { LucideIcon("Route", glyph) }
        val camera = if (following) t("guidance.camera.modes.${cameraMode.id}") else t("guidance.camera.resume")
        MapControlButton(onCamera, Modifier.semantics { contentDescription = camera }, size) {
            if (following && cameraMode == CameraMode.NorthUp) {
                CompassNeedle(Modifier.size(glyph))
            } else LucideIcon(if (following) CAMERA_ICONS.getValue(cameraMode) else "LocateFixed", glyph)
        }
    }
}

/** The sheet's peek while driving to the end: time left large, then arrival and distance, and End (`GuidanceEta`). */
@Composable
fun GuidanceSummary(remainingSeconds: Double, arrival: String, distance: String, onEnd: () -> Unit, onExpand: () -> Unit) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClick = onExpand).padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    formatDurationParts(remainingSeconds).forEachIndexed { i, part ->
                        if (i > 0) append(" ")
                        append(part.value.toString())
                        withStyle(SpanStyle(fontSize = 20.sp)) { append(" " + t(DURATION_UNIT_KEYS.getValue(part.unit))) }
                    }
                },
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"),
                color = colors.primary,
                maxLines = 1,
            )
            Text("$arrival · $distance", style = MaterialTheme.typography.bodyLarge.copy(fontFeatureSettings = "tnum"), color = colors.onSurfaceVariant, maxLines = 1)
        }
        val label = t("guidance.exit")
        FilledTonalButton(onClick = onEnd, modifier = Modifier.semantics { contentDescription = label }) { Text(t("guidance.exitShort")) }
    }
}

/** Arrived: a flag, where, when, and Continue for a next leg or Done, with [keepGoing] after a roam (`ArrivalPanel`). */
@Composable
fun ArrivalPanel(
    destination: String?,
    arrivedAt: String,
    hasNext: Boolean,
    onContinue: () -> Unit,
    onDone: () -> Unit,
    keepGoing: String? = null,
    onKeepGoing: () -> Unit = {},
) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 16.dp, top = 4.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Surface(shape = RoundedCornerShape(12.dp), color = colors.primaryContainer, contentColor = colors.onPrimaryContainer, modifier = Modifier.size(48.dp)) {
            Box(contentAlignment = Alignment.Center) { LucideIcon("Flag", 24.dp) }
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(destination ?: t("guidance.arrival.destination"), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(t("guidance.arrival.at", mapOf("time" to arrivedAt)), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (hasNext) Button(onClick = onContinue) { Text(t("guidance.arrival.continue")) }
        else {
            keepGoing?.let {
                FilledTonalButton(onClick = onKeepGoing) { Text(it, maxLines = 1) }
                Spacer(Modifier.width(8.dp))
            }
            Button(onClick = onDone) { Text(t("guidance.arrival.done")) }
        }
    }
}

/** A segment change: what to do, what follows and Go (`SegmentHandoff`). */
@Composable
fun HandoffCard(handoff: Handoff, onGo: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    Surface(modifier.fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shadowElevation = 4.dp) {
        Row(Modifier.padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(handoffText(handoff, t), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            Button(onClick = onGo) { Text(t("guidance.handoff.go")) }
        }
    }
}

/** The expanded sheet (`GuidanceMenu`): Routes, Steps and the marker, then map view, map faces, sound and, when given, speed. */
@Composable
fun GuidanceMenu(
    cameraMode: CameraMode,
    bearingMode: BearingMode,
    sound: SoundMode,
    marker: VehicleChoice,
    onRoutes: (() -> Unit)?,
    onSteps: () -> Unit,
    onMarker: () -> Unit,
    onCameraMode: (CameraMode) -> Unit,
    onBearingMode: (BearingMode) -> Unit,
    onSound: (SoundMode) -> Unit,
    speedDisplay: SpeedDisplay? = null,
    onSpeedDisplay: (SpeedDisplay) -> Unit = {},
    extraRows: @Composable () -> Unit = {},
    showSteps: Boolean = true,
) {
    val t = rememberTranslate()
    val title = t("guidance.menu.title")
    Column(Modifier.fillMaxWidth().padding(bottom = 16.dp).semantics { paneTitle = title }) {
        HorizontalDivider()
        extraRows()
        onRoutes?.let { GuidanceMenuRow(t("guidance.menu.routes"), { LucideIcon("Route", 20.dp) }, onClick = it) }
        if (showSteps) GuidanceMenuRow(t("guidance.menu.steps"), { LucideIcon("ListOrdered", 20.dp) }, onClick = onSteps)
        GuidanceMenuRow(t("guidance.vehicle.title"), { VehicleSwatch(marker) }, t("guidance.vehicle.indicators.${marker.indicator.id}"), onMarker)
        HorizontalDivider()
        Choice(t("guidance.settings.cameraMode"), CameraMode.entries, cameraMode, { t("guidance.camera.modes.${it.id}") }, onCameraMode)
        Choice(t("guidance.settings.bearingMode"), BearingMode.entries, bearingMode, { t("guidance.camera.bearing.${it.id}") }, onBearingMode)
        Choice(t("guidance.sound.title"), SoundMode.entries, sound, { t("guidance.sound.${it.id}") }, onSound)
        speedDisplay?.let { Choice(t("guidance.settings.speedDisplay"), SpeedDisplay.entries, it, { d -> t("guidance.speed.displaysShort.${d.id}") }, onSpeedDisplay) }
    }
}

@Composable
internal fun <T> Choice(title: String, options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.semantics { heading() })
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, option ->
                SegmentedButton(selected = option == selected, onClick = { onSelect(option) }, shape = SegmentedButtonDefaults.itemShape(i, options.size)) {
                    Text(label(option), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** The upcoming steps (`GuidanceSteps`), each with its arrow, text and distance. */
@Composable
fun GuidanceSteps(steps: List<NavStep>, look: (NavStep) -> ManeuverLook, distance: (NavStep) -> String, text: (NavStep) -> String, maxHeight: Dp, onBack: () -> Unit) {
    val t = rememberTranslate()
    Column(Modifier.fillMaxWidth().heightIn(max = maxHeight).padding(bottom = 16.dp)) {
        GuidancePanelHeader(t("guidance.menu.steps"), onBack)
        LazyColumn(Modifier.weight(1f, fill = false)) {
            items(steps) { step ->
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 24.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    ManeuverIcon(look(step), Modifier.size(24.dp))
                    Text(text(step), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(distance(step), style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}
