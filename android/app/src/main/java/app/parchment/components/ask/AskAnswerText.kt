package app.parchment.components.ask

import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import app.parchment.R
import app.parchment.components.ui.rememberReduceMotion
import app.parchment.lib.ask.AnswerPart
import app.parchment.lib.ask.revealWords
import app.parchment.lib.ask.splitMentions

private const val WORD_STEP_MS = 14L
private const val WORD_FADE_MS = 250L
private const val PIN = "pin"

/**
 * `AskAnswer.vue`: the answer, the first mention of each cited place a link to it with a pin. An answer that arrives while
 * the user watches ([reveals]) fades in word by word; unrevealed words are drawn clear, so the layout never shifts.
 */
@Composable
fun AskAnswerText(text: String, names: List<String>, reveals: Boolean, onMention: (Int) -> Unit, modifier: Modifier = Modifier) {
    val reduceMotion = rememberReduceMotion()
    var elapsed by rememberSaveable(text) { mutableLongStateOf(if (reveals && !reduceMotion) 0L else Long.MAX_VALUE) }
    val parts = remember(text, names) { splitMentions(text, names) }
    val words = remember(parts) { parts.sumOf { if (it is AnswerPart.Text) revealWords(it.text).size else 1 } }
    LaunchedEffect(text) {
        if (elapsed == Long.MAX_VALUE) return@LaunchedEffect
        val start = withFrameMillis { it } - elapsed
        val end = words * WORD_STEP_MS + WORD_FADE_MS
        while (elapsed < end) elapsed = withFrameMillis { it } - start
        elapsed = Long.MAX_VALUE
    }
    val color = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.primary
    val annotated = buildAnswer(parts, color, accent, elapsed, onMention)
    val pin = remember(accent) {
        mapOf(PIN to InlineTextContent(Placeholder(1.em, 1.em, PlaceholderVerticalAlign.TextCenter)) {
            Icon(painterResource(R.drawable.ic_location_on), contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
        })
    }
    Text(annotated, style = MaterialTheme.typography.bodyLarge, inlineContent = pin, modifier = modifier)
}

private fun alphaOf(index: Int, elapsed: Long): Float =
    if (elapsed == Long.MAX_VALUE) 1f else ((elapsed - index * WORD_STEP_MS).toFloat() / WORD_FADE_MS).coerceIn(0f, 1f)

private fun buildAnswer(parts: List<AnswerPart>, color: Color, accent: Color, elapsed: Long, onMention: (Int) -> Unit): AnnotatedString =
    buildAnnotatedString {
        var index = 0
        for (part in parts) when (part) {
            is AnswerPart.Text -> revealWords(part.text).forEach { word ->
                withStyle(SpanStyle(color = color.copy(alpha = color.alpha * alphaOf(index++, elapsed)))) { append(word) }
            }
            is AnswerPart.Mention -> {
                val alpha = alphaOf(index++, elapsed)
                val link = LinkAnnotation.Clickable(
                    tag = "place-${part.index}",
                    styles = TextLinkStyles(SpanStyle(color = accent.copy(alpha = alpha), fontWeight = FontWeight.Medium)),
                ) { onMention(part.index) }
                appendInlineContent(PIN, " ")
                withLink(link) { append(part.name) }
            }
        }
    }
