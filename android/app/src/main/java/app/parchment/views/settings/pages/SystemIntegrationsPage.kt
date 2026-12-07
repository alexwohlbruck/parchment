package app.parchment.views.settings.pages

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.SettingsPlaceholder
import app.parchment.router.Route

@Composable
fun SystemIntegrationsPage(route: Route, onBack: () -> Unit) = SettingsPlaceholder(stringResource(R.string.settings__system_integrations__title), route, onBack)
