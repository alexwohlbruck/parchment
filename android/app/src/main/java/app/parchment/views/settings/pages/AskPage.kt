package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.components.settings.menuRow
import app.parchment.components.settings.switchRow
import app.parchment.components.ui.ConfirmDialog
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.ask.ASK_KEEP_DAYS_OPTIONS
import app.parchment.lib.ask.AskUsage
import app.parchment.lib.ask.askUsage
import app.parchment.lib.ask.formatResetDay
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.types.AskPreferences
import java.text.NumberFormat
import kotlinx.coroutines.launch

/** Settings → Ask (`AskPage.vue`): whether Ask is on and suggested, what it may use, history, the key, and this month's questions. */
@Composable
fun AskPage(route: Route, onBack: () -> Unit) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val values by container.askPreferencesStore.preferences.collectAsStateWithLifecycle()
    val threads by container.askHistoryStore.entries.collectAsStateWithLifecycle()
    val ask by container.askStore.state.collectAsStateWithLifecycle()
    var confirmingClear by remember { mutableStateOf(false) }
    LaunchedEffect(route) {
        container.askHistoryStore.load()
        container.askService.loadAccess(fresh = true)
    }

    fun update(change: (AskPreferences) -> AskPreferences) = scope.launch {
        if (!container.askPreferencesStore.update(change)) snackbar.showSnackbar(t("settings.ask.saveFailed"))
    }
    fun icon(name: String): @Composable () -> Unit = { LucideIcon(name, 20.dp) }

    val target = (route as? Route.AskSettings)?.section
    val sections = if (values.enabled) listOf("ask", "ask-data", "ask-history", "ask-key") else listOf("ask")
    SettingsPage(t("settings.ask.title"), onBack, snackbarHostState = snackbar, scrollToItem = sections.indexOf(target).takeIf { it >= 0 }) {
        item {
            SettingsSection(
                title = t("settings.ask.title"),
                flash = target == "ask",
                rows = listOfNotNull(
                    switchRow(t("settings.ask.enabled.title"), icon("MessageCircleQuestion"), values.enabled, t("settings.ask.enabled.description")) { on ->
                        update { it.copy(enabled = on) }
                    },
                    if (!values.enabled) null else switchRow(t("settings.ask.suggest.title"), icon("CornerDownLeft"), values.suggest, t("settings.ask.suggest.description")) { on ->
                        update { it.copy(suggest = on) }
                    },
                ),
            )
        }
        if (!values.enabled) return@SettingsPage
        item {
            SettingsSection(
                title = t("settings.ask.data.title"),
                flash = target == "ask-data",
                rows = listOf(
                    switchRow(t("settings.ask.shareLocation.title"), icon("LocateFixed"), values.shareLocation, t("settings.ask.shareLocation.description")) { on ->
                        update { it.copy(shareLocation = on) }
                    },
                    switchRow(t("settings.ask.webSearch.title"), icon("Globe"), values.webSearch, t("settings.ask.webSearch.description")) { on ->
                        update { it.copy(webSearch = on) }
                    },
                ),
            )
        }
        item {
            SettingsSection(
                title = t("settings.ask.history.title"),
                flash = target == "ask-history",
                rows = listOfNotNull(
                    switchRow(t("settings.ask.history.save.title"), icon("History"), values.saveHistory, t("settings.ask.history.save.description")) { on ->
                        update { it.copy(saveHistory = on) }
                    },
                    if (!values.saveHistory) null else menuRow(
                        t("settings.ask.history.keep.title"), icon("Timer"),
                        options = ASK_KEEP_DAYS_OPTIONS.map { it.toString() to t("settings.ask.history.keep.options.$it") },
                        selected = values.keepDays.toString(),
                        onSelect = { days -> update { it.copy(keepDays = days.toInt()) } },
                        supporting = t("settings.ask.history.keep.description"),
                    ),
                    SettingsRow(
                        headline = t("settings.ask.history.clear.title"),
                        supporting = t.plural("settings.ask.history.clear.description", threads.size, mapOf("count" to threads.size.toString())),
                        leading = icon("Trash2"),
                        below = {
                            Row(Modifier.padding(top = 4.dp, bottom = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { navigator.navigate(Route.Ask()) }) { Text(t("settings.ask.history.see")) }
                                OutlinedButton(
                                    onClick = { confirmingClear = true },
                                    enabled = threads.isNotEmpty(),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                ) { Text(t("settings.ask.history.clear.action")) }
                            }
                        },
                    ),
                ),
            )
        }
        item {
            SettingsSection(
                title = t("settings.ask.key.title"),
                flash = target == "ask-key",
                rows = listOf(
                    SettingsRow(
                        headline = t("settings.ask.key.item"),
                        supporting = t("settings.ask.key.description"),
                        leading = icon("KeyRound"),
                        trailing = { Text(t("settings.ask.key.action"), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) },
                        onClick = { navigator.navigate(Route.Integrations(focus = "openrouter")) },
                    ),
                ),
            )
        }
        askUsage(ask.access)?.let { usage -> item { Usage(usage, t("settings.ask.usage.title")) } }
    }
    if (confirmingClear) ConfirmDialog(
        title = t("settings.ask.history.clear.confirmTitle"),
        text = t("settings.ask.history.clear.confirmDescription"),
        confirmLabel = t("settings.ask.history.clear.action"),
        destructive = true,
        onConfirm = {
            confirmingClear = false
            scope.launch { container.askHistoryStore.clear() }
        },
        onDismiss = { confirmingClear = false },
    )
}

/** `AskUsageSection.vue`: questions used of the month's allowance over a meter that turns to the error colour at 90 %. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun Usage(usage: AskUsage, title: String) {
    val t = rememberTranslate()
    val label = t("ask.usage.questions")
    Column {
        app.parchment.components.settings.SettingsSectionTitle(title)
        Surface(color = ListItemDefaults.segmentedColors().containerColor, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(NumberFormat.getIntegerInstance().format(usage.used), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text(t("ask.usage.of", mapOf("limit" to NumberFormat.getIntegerInstance().format(usage.limit))), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                LinearProgressIndicator(
                    progress = { (usage.used.toFloat() / usage.limit.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = if (usage.isNearLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth().semantics { contentDescription = label },
                )
                Text(t("ask.usage.resets", mapOf("date" to formatResetDay(usage.resetsAt))), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
