package app.parchment.components.directions.preferences

import app.parchment.components.ui.baseContainer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.directions.MODE_ICONS
import app.parchment.lib.directions.PreferenceSection
import app.parchment.lib.directions.customModelErrorKey
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.lib.preferences.ROUTING_MODES
import app.parchment.types.SelectedMode
import kotlinx.serialization.json.JsonPrimitive

private const val CUSTOM_MODEL_KEY = "customModelOverride"
private const val CUSTOM_MODEL_PLACEHOLDER = """{ "priority": [...], "speed": [...] }"""

/**
 * Route preferences in Directions (`RoutingPreferences.vue`): General, a mode tab that follows [selectedMode] (the last
 * one used with All modes), that mode's fields, and the collapsed custom model. Changes write through at once.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun RoutingPreferencesSheet(selectedMode: String, onDismiss: () -> Unit) {
    val container = LocalAppContainer.current
    val store = container.navigationPreferencesStore
    val t = rememberTranslate()
    var tab by rememberSaveable(selectedMode) {
        val preferred = if (selectedMode == SelectedMode.MULTI) store.routingTab.value else selectedMode
        mutableStateOf(preferred.takeIf { it in ROUTING_MODES } ?: SelectedMode.WALKING)
    }
    LaunchedEffect(Unit) { container.routingEnginesStore.refresh() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(),
        containerColor = MaterialTheme.colorScheme.baseContainer,
    ) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                t("directions.preferences.title"),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(horizontal = 16.dp).semantics { heading() },
            )
            SettingsSection(
                routingRows(PreferenceSection.General, PreferenceLayout.Compact),
                Modifier.padding(horizontal = 16.dp),
                title = t("directions.preferences.general"),
            )
            Column {
                PrimaryTabRow(
                    selectedTabIndex = ROUTING_MODES.indexOf(tab),
                    containerColor = MaterialTheme.colorScheme.baseContainer,
                ) {
                    ROUTING_MODES.forEach { mode ->
                        val label = t("directions.preferences.modes.$mode")
                        Tab(
                            selected = mode == tab,
                            onClick = {
                                tab = mode
                                if (selectedMode == SelectedMode.MULTI) store.setRoutingTab(mode)
                            },
                            icon = { LucideIcon(MODE_ICONS.getValue(mode), 22.dp) },
                            modifier = Modifier.semantics { contentDescription = label },
                        )
                    }
                }
                val spatial = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
                val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
                AnimatedContent(
                    targetState = tab,
                    transitionSpec = {
                        val forward = ROUTING_MODES.indexOf(targetState) > ROUTING_MODES.indexOf(initialState)
                        (slideInHorizontally(spatial) { if (forward) it / 4 else -it / 4 } + fadeIn(effects)) togetherWith
                            (slideOutHorizontally(spatial) { if (forward) -it / 4 else it / 4 } + fadeOut(effects))
                    },
                    label = "mode tab",
                ) { mode ->
                    SettingsSection(
                        routingRows(modeSection(mode), PreferenceLayout.Compact),
                        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        title = t("directions.preferences.modes.$mode"),
                    )
                }
            }
            SettingsSection(listOf(customModelRow(t)), Modifier.padding(horizontal = 16.dp))
        }
    }
}

/** Advanced: the raw custom model, collapsed until asked for. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun customModelRow(t: Translate): SettingsRow {
    val store = LocalAppContainer.current.navigationPreferencesStore
    val routing by store.routing.collectAsStateWithLifecycle()
    var open by rememberSaveable { mutableStateOf(false) }
    var text by remember { mutableStateOf((routing.general[CUSTOM_MODEL_KEY] as? JsonPrimitive)?.content.orEmpty()) }
    val chevron by animateFloatAsState(if (open) 180f else 0f, MaterialTheme.motionScheme.fastSpatialSpec(), label = "chevron")
    val error = customModelErrorKey(text)?.let { t(it) }
    return SettingsRow(
        headline = t("directions.preferences.advanced"),
        leading = { LucideIcon("Code", 20.dp) },
        trailing = { Icon(painterResource(R.drawable.ic_expand_more), contentDescription = null, modifier = Modifier.rotate(chevron)) },
        onClick = { open = !open },
        below = {
            AnimatedVisibility(open, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { value ->
                        text = value
                        if (value.isEmpty()) store.removeGeneral(CUSTOM_MODEL_KEY) else store.setRouting(SelectedMode.WALKING, CUSTOM_MODEL_KEY, JsonPrimitive(value))
                    },
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                    placeholder = { Text(CUSTOM_MODEL_PLACEHOLDER, fontFamily = FontFamily.Monospace) },
                    supportingText = { Text(error ?: t("directions.preferences.customModel")) },
                    isError = error != null,
                    minLines = 4,
                    maxLines = 10,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false),
                )
            }
        },
    )
}
