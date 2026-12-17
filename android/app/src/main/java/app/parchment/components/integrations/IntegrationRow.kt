package app.parchment.components.integrations

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.style.TextOverflow
import app.parchment.components.settings.SettingsRow
import app.parchment.components.ui.t
import app.parchment.lib.i18n.Translate
import app.parchment.lib.integrations.IntegrationCatalog
import app.parchment.lib.integrations.IntegrationEntry
import app.parchment.lib.integrations.IntegrationStatus

/** An integration in a list: its logo, name, what it does and costs, and whether it's connected. */
fun integrationRow(entry: IntegrationEntry, degraded: Set<String>, t: Translate, onClick: (() -> Unit)?) = SettingsRow(
    headline = entry.integration.name,
    supporting = listOfNotNull(
        t("settings.integrations.descriptions.${entry.integration.id}"),
        t("settings.integrations.filter.paid").takeIf { entry.integration.paid == true },
        t("settings.integrations.filter.cloud").takeIf { entry.integration.cloud == true },
    ).joinToString(" · "),
    leading = { IntegrationTile(entry.integration) },
    trailing = { StatusText(IntegrationCatalog.status(entry, degraded)) },
    onClick = onClick,
)

@Composable
private fun StatusText(status: IntegrationStatus) {
    val colors = MaterialTheme.colorScheme
    val (key, color) = when (status) {
        IntegrationStatus.NotConnected -> "settings.integrations.filter.notConnected" to colors.outline
        IntegrationStatus.Disabled -> "settings.integrations.filter.disabled" to colors.outline
        IntegrationStatus.Degraded -> "settings.integrations.degraded.label" to colors.error
        IntegrationStatus.Connected -> "settings.integrations.filter.connected" to colors.onSurfaceVariant
    }
    Text(t(key), style = MaterialTheme.typography.bodySmall, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
}
