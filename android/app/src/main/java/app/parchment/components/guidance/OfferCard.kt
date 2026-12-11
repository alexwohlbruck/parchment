package app.parchment.components.guidance

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.rememberTranslate

/**
 * A better way offered mid-trip (`GuidanceNotices`' offer): what it gains in the big text, how under it, Switch, and a
 * close button whose ring runs out over [seconds]; running out dismisses it. A new [key] starts the ring again.
 */
@Composable
fun OfferCard(key: Any, headline: String, detail: String?, seconds: Int, onAccept: () -> Unit, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val t = rememberTranslate()
    val remaining = remember(key) { Animatable(1f) }
    LaunchedEffect(key) {
        remaining.animateTo(0f, tween(seconds * 1000, easing = LinearEasing))
        onDismiss()
    }
    ElevatedCard(modifier.fillMaxWidth()) {
        Row(Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(headline, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                detail?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Button(onClick = onAccept, modifier = Modifier.heightIn(min = 48.dp)) { Text(t("guidance.alternatives.switch")) }
            val close = t("guidance.menu.close")
            IconButton(onClick = onDismiss, modifier = Modifier.size(48.dp).semantics { contentDescription = close }) {
                Box(contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(progress = { remaining.value }, modifier = Modifier.size(40.dp), strokeWidth = 2.dp, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
                    LucideIcon("X", 18.dp)
                }
            }
        }
    }
}
