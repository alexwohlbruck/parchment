package app.parchment.components.ask

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import app.parchment.R

/** The server's limit on a question. */
private const val MAX_QUESTION = 500

/**
 * `AskComposer.vue` as Google Messages' field: a pill with the text, growing to five lines, and a send button that turns
 * into Stop while a question runs.
 */
@Composable
fun AskComposer(
    text: String,
    onText: (String) -> Unit,
    placeholder: String,
    isRunning: Boolean,
    onSend: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    focus: FocusRequester? = null,
    onFocused: () -> Unit = {},
) {
    val canSend = text.isNotBlank() && !isRunning
    val submit = { if (canSend) onSend() }
    Surface(
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 8.dp),
    ) {
        Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f).padding(start = 20.dp, top = 13.dp, bottom = 13.dp)) {
                if (text.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                BasicTextField(
                    value = text,
                    onValueChange = { onText(it.take(MAX_QUESTION)) },
                    textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submit() }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                        .onFocusChanged { if (it.isFocused) onFocused() }
                        .semantics { contentDescription = placeholder },
                )
            }
            val stop = stringResource(R.string.general__cancel)
            val send = stringResource(R.string.ask__title)
            FilledIconButton(
                onClick = if (isRunning) onStop else submit,
                enabled = isRunning || canSend,
                shape = CircleShape,
                modifier = Modifier.padding(end = 6.dp, bottom = 6.dp).size(36.dp).semantics { contentDescription = if (isRunning) stop else send },
            ) {
                Icon(painterResource(if (isRunning) R.drawable.ic_stop else R.drawable.ic_arrow_upward), contentDescription = null, modifier = Modifier.size(20.dp))
            }
        }
    }
}
