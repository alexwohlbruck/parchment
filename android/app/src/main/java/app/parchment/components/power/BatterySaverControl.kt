package app.parchment.components.power

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.map.controls.MapControlButton
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.power.PowerSaver
import app.parchment.lib.power.isStronger
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * `BatterySaverControl.vue`: a leaf while battery saver is on, opening its settings. When only the system's Battery
 * Saver has it on, the leaf says so instead.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatterySaverControl(modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val container = LocalAppContainer.current
    val power = container.powerStore
    val navigator = LocalAppNavigator.current
    val saving by power.saving.collectAsStateWithLifecycle()
    val choice by power.choice.collectAsStateWithLifecycle()
    val fromBattery by power.fromBattery.collectAsStateWithLifecycle()

    AnnounceAutoSaver()

    AnimatedVisibility(saving, modifier, enter = fadeIn(), exit = fadeOut()) {
        val tooltip = rememberTooltipState(isPersistent = true)
        val scope = rememberCoroutineScope()
        val systemOnly = choice == PowerSaver.Off && fromBattery == PowerSaver.Off
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = {
                RichTooltip(title = { Text(t("powerSaver.indicator")) }) { Text(t("powerSaver.system")) }
            },
            state = tooltip,
        ) {
            MapControlButton(onClick = {
                if (systemOnly) scope.launch { tooltip.show() } else navigator.navigate(Route.Behavior(BATTERY_SAVER_SECTION))
            }) {
                Icon(painterResource(R.drawable.ic_eco), contentDescription = t("powerSaver.indicator"))
            }
        }
    }
}

/** The map changing look on its own needs a reason on screen. */
@Composable
private fun AnnounceAutoSaver() {
    val t = rememberTranslate()
    val container = LocalAppContainer.current
    val power = container.powerStore
    LaunchedEffect(power) {
        var previous = power.fromBattery.value
        power.fromBattery.collect { next ->
            if (isStronger(next, previous) && isStronger(next, power.choice.value)) {
                val percent = ((power.battery.value?.level ?: 0.0) * 100).roundToInt()
                container.historyStore.show(t("powerSaver.autoOn.${next.id}", mapOf("percent" to percent.toString())))
            }
            previous = next
        }
    }
}

const val BATTERY_SAVER_SECTION = "battery-saver"
