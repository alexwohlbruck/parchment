package app.parchment.views.settings.pages

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.components.settings.SettingsPage
import app.parchment.components.settings.SettingsRow
import app.parchment.components.settings.SettingsSection
import app.parchment.lib.i18n.Translate
import app.parchment.lib.i18n.rememberTranslate
import app.parchment.services.moderation.ContentReport
import app.parchment.services.moderation.ReportStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

/** `ReportList.vue`: reports waiting for a moderator, resolved, dismissed or reopened in place. */
@Composable
fun ReportsPage(onBack: () -> Unit) {
    val moderation = LocalAppContainer.current.moderationService
    val t = rememberTranslate()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var status by remember { mutableStateOf(ReportStatus.Open) }
    var reports by remember { mutableStateOf<List<ContentReport>?>(null) }

    LaunchedEffect(status) {
        reports = null
        reports = runCatching { moderation.reports(status) }.getOrDefault(emptyList())
    }

    fun setStatus(report: ContentReport, next: ReportStatus) {
        scope.launch {
            runCatching { moderation.setStatus(report.id, next) }
                .onSuccess { reports = reports?.filter { it.id != report.id } }
                .onFailure { snackbar.showSnackbar(t("settings.reports.updateFailed")) }
        }
    }

    SettingsPage(t("settings.reports.title"), onBack, snackbarHostState = snackbar) {
        item {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                ReportStatus.entries.forEachIndexed { index, option ->
                    SegmentedButton(
                        selected = status == option,
                        onClick = { status = option },
                        shape = SegmentedButtonDefaults.itemShape(index, ReportStatus.entries.size),
                        label = { Text(t("settings.reports.status.${option.id}"), maxLines = 1) },
                    )
                }
            }
        }
        val loaded = reports
        item {
            when {
                loaded == null -> SettingsSection(listOf(SettingsRow(headline = "", loading = true)))
                loaded.isEmpty() -> Text(
                    t("settings.reports.empty"),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
                else -> SettingsSection(loaded.map { reportRow(it, t, ::setStatus) })
            }
        }
    }
}

private fun reportRow(report: ContentReport, t: Translate, setStatus: (ContentReport, ReportStatus) -> Unit) = SettingsRow(
    headline = t(report.reason.labelKey),
    supporting = listOfNotNull(t(report.contentType.labelKey), reportedAt(report.createdAt)).joinToString(" · "),
    caption = { ReportBody(report, t) },
    below = {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (report.status == ReportStatus.Open) {
                Button(onClick = { setStatus(report, ReportStatus.Resolved) }) { Text(t("settings.reports.resolve")) }
                FilledTonalButton(onClick = { setStatus(report, ReportStatus.Dismissed) }) { Text(t("settings.reports.dismiss")) }
            } else {
                FilledTonalButton(onClick = { setStatus(report, ReportStatus.Open) }) { Text(t("settings.reports.reopen")) }
            }
        }
    },
)

@Composable
private fun ReportBody(report: ContentReport, t: Translate) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        report.context.text?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
        report.details?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant) }
        val author = report.context.authorName ?: report.authorKey
        val reporter = report.reporterEmail?.let { t("settings.reports.reportedBy", mapOf("email" to it)) } ?: t("settings.reports.deletedReporter")
        Text(
            listOfNotNull(author?.let { t("settings.reports.author", mapOf("author" to it)) }, report.context.placeName, reporter).joinToString(" · "),
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
        )
    }
}

/** The web's `dayjs(createdAt).format('lll')`. */
private fun reportedAt(createdAt: String): String? = runCatching {
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).format(Instant.parse(createdAt).atZone(ZoneId.systemDefault()))
}.getOrNull()
