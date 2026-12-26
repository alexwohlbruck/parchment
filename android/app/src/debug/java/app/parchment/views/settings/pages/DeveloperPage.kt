package app.parchment.views.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.material3.Text
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.LaunchTimesSection
import app.parchment.components.settings.SettingsIcon
import app.parchment.components.settings.developer.BatteryRunSection
import app.parchment.components.settings.developer.BuildingShadeSection
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.lib.AppInfo
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.stores.developer.DeveloperSettings

/** Settings → Developer, debug builds only: the tools from `DeveloperPage.vue` that make sense in the app. */
@Composable
fun DeveloperPage(onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val t = rememberTranslate()
    val settings = remember { DeveloperSettings(context) }
    val server by container.serverStore.selected.collectAsStateWithLifecycle()
    var simulate by remember { mutableStateOf(settings.simulateNavigation) }
    var rate by remember { mutableIntStateOf(settings.rate) }

    fun apply() {
        settings.simulateNavigation = simulate
        settings.rate = rate
        settings.speedMps?.let(container::simulateGuidance) ?: container.stopSimulatingGuidance()
    }

    SettingsPage(t("settings.developer.title"), onBack) {
        item {
            SettingsSection(
                title = t("settings.developer.gpxSimulator.title"),
                rows = listOf(
                    switchRow(t("settings.developer.gpxSimulator.simulateNavigation"), { SettingsIcon(painterResource(R.drawable.ic_navigation)) }, simulate,
                        t("settings.developer.gpxSimulator.simulateNavigationDescription")) {
                        simulate = it
                        apply()
                    },
                    menuRow(
                        t("settings.developer.gpxSimulator.playbackSpeed"), { SettingsIcon(painterResource(R.drawable.ic_speed)) },
                        options = DeveloperSettings.RATES.map { it.toString() to "$it×" },
                        selected = rate.toString(),
                        onSelect = {
                            rate = it.toInt()
                            apply()
                        },
                    ),
                ),
            )
        }
        item { LaunchTimesSection() }
        item { BuildingShadeSection() }
        item { BatteryRunSection() }
        item {
            SettingsSection(
                title = t("settings.developer.info.title"),
                footer = t("settings.developer.info.description"),
                rows = listOf(
                    SettingsRow(t("settings.developer.info.modeTitle"), t("settings.developer.info.modeDescription"),
                        leading = { SettingsIcon(painterResource(R.drawable.ic_code)) }),
                    SettingsRow(AppInfo.NAME, trailing = { Text(AppInfo.VERSION) }),
                    SettingsRow(t("auth.signIn.server"), trailing = { Text(server.removePrefix("https://").removePrefix("http://")) }),
                ),
            )
        }
    }
}
