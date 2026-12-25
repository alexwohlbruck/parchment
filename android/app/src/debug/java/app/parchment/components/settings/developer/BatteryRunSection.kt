package app.parchment.components.settings.developer

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.copyText
import app.parchment.dev.battery.BatteryReport
import app.parchment.dev.battery.BatteryRun
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.power.PowerSaver
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** `BatteryRunSection.vue`: record battery drain through a navigation run and copy the result. */
@Composable
fun BatteryRunSection() {
    val t = rememberTranslate()
    val context = LocalContext.current
    val guidance = LocalAppContainer.current.guidanceStore
    val run by BatteryRun.state.collectAsStateWithLifecycle()
    val power = LocalAppContainer.current.powerStore
    val choice by power.choice.collectAsStateWithLifecycle()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            now = System.currentTimeMillis()
        }
    }
    val running = run.startedAt != null
    val elapsed = run.startedAt?.let { now - it } ?: run.readings.lastOrNull()?.t ?: 0
    val level = run.readings.lastOrNull()?.level?.let { " · ${(it * 100).roundToInt()}%" }.orEmpty()
    val report = remember(run) { BatteryRun.report() }

    SettingsSection(
        title = t("settings.developer.batteryRun.title"),
        footer = t("settings.developer.batteryRun.description"),
        rows = listOfNotNull(
            SettingsRow("Battery saver", "Navigation's side of battery saver: normal caps the frame rate, extreme also turns 3D off.",
                leading = { SettingsIcon(painterResource(R.drawable.ic_eco)) },
                trailing = { Text(choice.id) },
                onClick = { power.setChoice(PowerSaver.entries[(choice.ordinal + 1) % PowerSaver.entries.size]) }),
            SettingsRow(
                "Record",
                "${BatteryReport.stopwatch(elapsed / 1000.0)} of ${BatteryReport.stopwatch(BatteryReport.RUN_DURATION_MS / 1000.0)}$level",
                leading = { SettingsIcon(painterResource(R.drawable.ic_battery_full)) },
                trailing = {
                    if (running) OutlinedButton(onClick = BatteryRun::stop) { Text("Stop") }
                    else FilledTonalButton(onClick = { BatteryRun.start(context, guidance) }) { Text("Start") }
                },
            ),
            report?.let {
                SettingsRow("Result", below = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SelectionContainer { Text(it, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace) }
                        OutlinedButton(onClick = {
                            copyText(context, it, "Copied")
                            copied = true
                        }) { Text(if (copied) "Copied" else "Copy") }
                    }
                })
            },
        ),
    )
}
