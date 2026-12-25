package app.parchment.components.quickedit

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.components.ui.WarningColor
import app.parchment.components.ui.groupedContainer
import app.parchment.lib.i18n.t
import app.parchment.types.TagUpgrade

/** `TagUpgradeCard.vue`: tags that are out of date, or a chain the place looks like, with the changes and what to do. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TagUpgradeCard(upgrade: TagUpgrade, apply: () -> Unit, decline: () -> Unit, ignore: () -> Unit) {
    val brand = upgrade.brand
    Card(Modifier.fillMaxWidth(), border = BorderStroke(1.dp, WarningColor.copy(alpha = 0.5f)), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.groupedContainer)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (brand != null) {
                    BrandLogo(brand.logoUrl, brand.name)
                } else {
                    Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) { LucideIcon("Sparkles", 18.dp, tint = WarningColor) }
                }
                Column(Modifier.weight(1f)) {
                    Text(brand?.let { t("quickEdit.upgrade.brandTitle", mapOf("brand" to it.name)) } ?: t("quickEdit.upgrade.title"), style = MaterialTheme.typography.titleSmall)
                    Text(
                        t(if (brand != null) "quickEdit.upgrade.brandHint" else "quickEdit.upgrade.hint"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            upgrade.changes.forEach { TagChangeRow(it) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.Center) {
                FilledTonalButton(onClick = apply) { Text(t("quickEdit.upgrade.apply")) }
                if (brand != null) TextButton(onClick = decline) { Text(t("quickEdit.upgrade.decline", mapOf("brand" to brand.name))) }
                TextButton(onClick = ignore) { Text(t("quickEdit.upgrade.ignore"), color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
