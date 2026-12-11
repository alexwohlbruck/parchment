package app.parchment.components.onboarding

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.styles.LocalDarkTheme
import app.parchment.lib.i18n.APP_LANGUAGES
import app.parchment.lib.i18n.appLocaleTag
import app.parchment.lib.i18n.setAppLanguage
import app.parchment.lib.i18n.t
import app.parchment.stores.ColorSchemePreference
import app.parchment.stores.UnitSystem
import app.parchment.styles.AccentChoice
import app.parchment.styles.swatch
import app.parchment.styles.wallpaperColorScheme

/** `ThemeStep.vue`: language, units, accent and appearance, each applied and synced as Settings does. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ThemeStep() {
    val container = LocalAppContainer.current
    val context = LocalContext.current
    val units by container.appStore.unitSystem.collectAsStateWithLifecycle()
    val accent by container.themeStore.accent.collectAsStateWithLifecycle()
    val scheme by container.themeStore.colorScheme.collectAsStateWithLifecycle()
    val language = appLocaleTag(LocalConfiguration.current.locales[0])

    OnboardingPage {
        OnboardingHeader(t("onboarding.theme.title"), t("onboarding.theme.description"), R.drawable.ic_palette)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Choice(t("onboarding.theme.languageLabel"), APP_LANGUAGES, language) { setAppLanguage(context, it) }
        }
        Choice(
            t("onboarding.theme.unitsLabel"),
            listOf(UnitSystem.Metric.id to t("onboarding.theme.metric"), UnitSystem.Imperial.id to t("onboarding.theme.imperial")),
            units.id,
        ) { id -> UnitSystem.entries.firstOrNull { it.id == id }?.let(container.appStore::setUnitSystem) }
        Section(t("onboarding.theme.colorLabel")) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                AccentChoice.entries.forEach { choice -> Swatch(choice, selected = choice == accent) { container.themeStore.setAccent(choice) } }
            }
        }
        Choice(
            t("onboarding.theme.modeLabel"),
            listOf(
                ColorSchemePreference.Auto.id to t("onboarding.theme.modes.auto"),
                ColorSchemePreference.Light.id to t("onboarding.theme.modes.light"),
                ColorSchemePreference.Dark.id to t("onboarding.theme.modes.dark"),
            ),
            scheme.id,
        ) { id -> ColorSchemePreference.entries.firstOrNull { it.id == id }?.let(container.themeStore::setColorScheme) }
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        content()
    }
}

@Composable
private fun Choice(title: String, options: List<Pair<String, String>>, selected: String, onSelect: (String) -> Unit) {
    Section(title) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, (id, label) ->
                SegmentedButton(
                    selected = id == selected,
                    onClick = { onSelect(id) },
                    shape = SegmentedButtonDefaults.itemShape(i, options.size),
                ) { Text(label, maxLines = 1) }
            }
        }
    }
}

@Composable
private fun Swatch(choice: AccentChoice, selected: Boolean, onClick: () -> Unit) {
    val color = when (choice) {
        AccentChoice.Wallpaper -> wallpaperColorScheme(LocalDarkTheme.current).primary
        is AccentChoice.Accent -> choice.color.swatch
    }
    val label = when (choice) {
        AccentChoice.Wallpaper -> t("settings.appearance.appTheme.color.values.wallpaper")
        is AccentChoice.Accent -> t("settings.appearance.appTheme.color.values.${choice.id}")
    }
    Box(
        Modifier
            .size(48.dp)
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics { contentDescription = label; this.selected = selected },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(40.dp).border(2.dp, if (selected) color else Color.Transparent, CircleShape).padding(4.dp)
                .background(color, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}
