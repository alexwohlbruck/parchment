package app.parchment.components.watch

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.parchment.LocalAppContainer
import app.parchment.components.ui.LucideIcon
import app.parchment.lib.i18n.rememberTranslate

/** While the watch guides (31k): says so, with *Continue here* to bring guidance back, and End for both. */
@Composable
fun WatchGuidingBanner(modifier: Modifier = Modifier) {
    val link = LocalAppContainer.current.watchLink
    val t = rememberTranslate()
    val shown by link.watchGuiding.collectAsStateWithLifecycle()
    AnimatedVisibility(
        visible = shown,
        modifier = modifier,
        enter = slideInVertically { -it } + fadeIn(),
        exit = slideOutVertically { -it } + fadeOut(),
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = MaterialTheme.shapes.extraLarge,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
        ) {
            Row(Modifier.padding(start = 20.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LucideIcon("Watch", 24.dp)
                Text(
                    t("watch.guidance.onWatch"),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = link::continueHere) { Text(t("watch.guidance.continueOnPhone")) }
                val end = t("guidance.exitShort")
                IconButton(onClick = link::endOnWatch, modifier = Modifier.semantics { contentDescription = end }) { LucideIcon("X", 20.dp) }
            }
        }
    }
}
