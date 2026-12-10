package app.parchment.components.ask

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.R
import app.parchment.lib.ask.AskThreadGroup
import app.parchment.lib.ask.threadGroups
import app.parchment.lib.i18n.t
import app.parchment.types.AskThread
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** `AskThreadList.vue`: saved conversations grouped by when each was last used, each with Remove. */
fun LazyListScope.askThreadList(threads: List<AskThread>, now: Long, onOpen: (AskThread) -> Unit, onRemove: (AskThread) -> Unit) {
    threadGroups(threads, now).forEach { (group, rows) ->
        item(key = "group-${group.key}") {
            Text(
                t("ask.history.groups.${group.key}"),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp),
            )
        }
        items(rows, key = { "thread-${it.id}" }) { ThreadRow(it, group, { onOpen(it) }, { onRemove(it) }) }
    }
}

@Composable
private fun ThreadRow(thread: AskThread, group: AskThreadGroup, onOpen: () -> Unit, onRemove: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onOpen).heightIn(min = 56.dp).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(thread.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Text(
                    threadTime(thread.at, group, DateFormat.is24HourFormat(LocalContext.current)),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End,
                )
            }
            if (thread.snippet.isNotEmpty()) {
                Text(thread.snippet, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onRemove) {
            Icon(painterResource(R.drawable.ic_close), contentDescription = t("ask.history.remove"), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
        }
    }
}

/** The clock time today and yesterday, the weekday this week, else the month and day. */
private fun threadTime(at: Long, group: AskThreadGroup, use24Hour: Boolean, locale: Locale = Locale.getDefault()): String {
    val skeleton = when (group) {
        AskThreadGroup.Today, AskThreadGroup.Yesterday -> if (use24Hour) "Hm" else "hm"
        AskThreadGroup.Week -> "EEEE"
        else -> "MMMd"
    }
    return DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
}
