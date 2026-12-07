package app.parchment.components.guidance

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.guidance.VEHICLE_COLORS
import app.parchment.lib.guidance.VehicleChoice
import app.parchment.lib.guidance.VehicleIndicator
import app.parchment.lib.guidance.indicatorsFor
import app.parchment.lib.i18n.rememberTranslate

private val INDICATOR_ICONS = mapOf(
    VehicleIndicator.Arrow to "Navigation2",
    VehicleIndicator.Hatchback to "Car",
    VehicleIndicator.Suv to "CarFront",
    VehicleIndicator.Pickup to "Truck",
    VehicleIndicator.Bike to "Bike",
)

/** The marker's icon in its colour, for a row's leading slot. */
@Composable
fun VehicleSwatch(choice: VehicleChoice) {
    val color = Color(android.graphics.Color.parseColor(choice.color))
    Box(Modifier.size(28.dp).clip(CircleShape).background(color), contentAlignment = Alignment.Center) {
        CompositionLocalProvider(LocalContentColor provides if (color.luminance() > 0.6f) Color.Black else Color.White) {
            LucideIcon(INDICATOR_ICONS.getValue(choice.indicator), 16.dp)
        }
    }
}

/** The web's `VehiclePicker`: how a mode's traveller is drawn, its model where the mode has any, and its colour. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VehiclePickerSheet(mode: String, choice: VehicleChoice, onPick: (VehicleIndicator?, String?) -> Unit, onDismiss: () -> Unit) {
    val t = rememberTranslate()
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(), containerColor = colors.surfaceContainerLow) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(t("guidance.vehicle.modes.$mode"), style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
            val indicators = indicatorsFor(mode)
            if (indicators.size > 1) SettingsSection(
                indicators.map { indicator ->
                    SettingsRow(
                        headline = t("guidance.vehicle.indicators.${indicator.id}"),
                        leading = { LucideIcon(INDICATOR_ICONS.getValue(indicator), 20.dp) },
                        trailing = { RadioButton(selected = indicator == choice.indicator, onClick = null) },
                        onClick = { onPick(indicator, null) },
                    )
                },
            )
            Text(t("guidance.vehicle.color"), style = MaterialTheme.typography.titleSmall, color = colors.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                VEHICLE_COLORS.forEach { hex ->
                    val selected = hex.equals(choice.color, ignoreCase = true)
                    val swatch = Color(android.graphics.Color.parseColor(hex))
                    Box(
                        Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(if (selected) 3.dp else 1.dp, if (selected) colors.primary else colors.outlineVariant, CircleShape)
                            .semantics { this.selected = selected }
                            .clickable(role = Role.RadioButton) { onPick(null, hex) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) {
                            CompositionLocalProvider(LocalContentColor provides if (swatch.luminance() > 0.6f) Color.Black else Color.White) {
                                LucideIcon("Check", 18.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}
