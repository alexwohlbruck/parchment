package app.parchment.components.identity

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** One button of an identity step. */
class StepAction(val label: String, val enabled: Boolean = true, val onClick: () -> Unit)

/** A step's buttons: the one to take, an alternative, and the way out. */
class StepActions(val primary: StepAction? = null, val secondary: StepAction? = null, val dismiss: StepAction? = null)

/** Lays out a step's body and its buttons: the dialogs stack them under the body, onboarding pins them in its bottom bar. */
typealias StepFrame = @Composable (actions: StepActions, body: @Composable ColumnScope.() -> Unit) -> Unit

val StackedStepFrame: StepFrame = { actions, body ->
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        body()
        actions.primary?.let { Button(onClick = it.onClick, enabled = it.enabled, modifier = Modifier.fillMaxWidth()) { Text(it.label) } }
        actions.secondary?.let { FilledTonalButton(onClick = it.onClick, enabled = it.enabled, modifier = Modifier.fillMaxWidth()) { Text(it.label) } }
        actions.dismiss?.let { TextButton(onClick = it.onClick, enabled = it.enabled, modifier = Modifier.fillMaxWidth()) { Text(it.label) } }
    }
}
