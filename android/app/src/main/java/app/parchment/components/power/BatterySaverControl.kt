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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import app.parchment.R
import app.parchment.components.map.controls.MapControlButton
import app.parchment.components.ui.rememberPowerSaveMode
import app.parchment.lib.i18n.rememberTranslate
import kotlinx.coroutines.launch

/** `BatterySaverControl.vue`: a leaf while battery saver is on, which says why the map looks plainer. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatterySaverControl(modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val saving = rememberPowerSaveMode()
    AnimatedVisibility(saving, modifier, enter = fadeIn(), exit = fadeOut()) {
        val tooltip = rememberTooltipState(isPersistent = true)
        val scope = rememberCoroutineScope()
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Below),
            tooltip = {
                RichTooltip(title = { Text(t("powerSaver.indicator")) }) { Text(t("powerSaver.system")) }
            },
            state = tooltip,
        ) {
            MapControlButton(onClick = { scope.launch { tooltip.show() } }) {
                Icon(painterResource(R.drawable.ic_eco), contentDescription = t("powerSaver.indicator"))
            }
        }
    }
}
