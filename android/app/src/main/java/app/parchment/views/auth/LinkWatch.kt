package app.parchment.views.auth

import app.parchment.components.ui.PageScaffold
import app.parchment.components.ui.PageTopAppBar
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.parchment.LocalAppContainer
import app.parchment.R
import app.parchment.components.auth.linkwatch.LinkWatchModel
import app.parchment.components.auth.linkwatch.LinkWatchModel.Phase
import app.parchment.components.ui.EmptyState
import app.parchment.lib.i18n.t
import app.parchment.router.LocalAppNavigator
import app.parchment.router.Route
import app.parchment.services.auth.DeviceCodeRequest
import app.parchment.services.auth.DeviceCodeService
import kotlinx.coroutines.launch

/** `LinkWatch.vue`: signs a watch in with the code it shows. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LinkWatch(route: Route.LinkWatch) {
    val container = LocalAppContainer.current
    val navigator = LocalAppNavigator.current
    val model = remember(route.code) { LinkWatchModel(DeviceCodeService(container.api), route.code) }
    val scope = rememberCoroutineScope()
    val home = { navigator.replace(Route.Map) }

    LaunchedEffect(model, model.code) { model.lookUp() }

    PageScaffold(
        topBar = {
            PageTopAppBar(
                title = { Text(t("watch.link.title")) },
                navigationIcon = {
                    IconButton(onClick = home) { Icon(painterResource(R.drawable.ic_close), contentDescription = t("general.close")) }
                },
            )
        },
        bottomBar = {
            Box(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(horizontal = 24.dp, vertical = 16.dp)) {
                when (model.phase) {
                    Phase.Entering -> Button(
                        onClick = { scope.launch { model.lookUp() } },
                        enabled = model.complete && !model.busy,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(t("general.continue")) }
                    is Phase.Confirming -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilledTonalButton(
                            onClick = { scope.launch { model.decline() } },
                            enabled = !model.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(t("general.cancel")) }
                        Button(
                            onClick = { scope.launch { model.approve() } },
                            enabled = !model.busy,
                            modifier = Modifier.weight(1f),
                        ) { Text(t("watch.link.signIn")) }
                    }
                    Phase.Done -> Button(onClick = home, modifier = Modifier.fillMaxWidth()) { Text(t("general.done")) }
                }
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (val phase = model.phase) {
                    Phase.Entering -> CodeField(model) { scope.launch { model.lookUp() } }
                    is Phase.Confirming -> Confirmation(phase.request)
                    Phase.Done -> EmptyState(t("watch.link.done"), null, Modifier.padding(top = 48.dp)) {
                        Icon(painterResource(R.drawable.ic_check_circle), contentDescription = null, modifier = Modifier.size(32.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CodeField(model: LinkWatchModel, onSubmit: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (!model.complete) focus.requestFocus() }
    OutlinedTextField(
        value = model.code,
        onValueChange = model::type,
        label = { Text(t("watch.link.codeLabel")) },
        singleLine = true,
        enabled = !model.busy,
        isError = model.failure != null,
        supportingText = model.failure?.let { { Text(t(it.key)) } },
        textStyle = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Characters,
            autoCorrectEnabled = false,
            keyboardType = KeyboardType.Ascii,
            imeAction = ImeAction.Go,
        ),
        keyboardActions = KeyboardActions(onGo = { onSubmit() }),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
private fun Confirmation(request: DeviceCodeRequest) {
    Column(
        Modifier.padding(top = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_watch),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(48.dp).padding(bottom = 8.dp),
        )
        Text(
            t("watch.link.confirm", mapOf("device" to t(request.platform.nameKey))),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Text(request.model, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
