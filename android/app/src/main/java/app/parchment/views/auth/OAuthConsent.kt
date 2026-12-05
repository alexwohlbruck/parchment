package app.parchment.views.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.PagePlaceholder
import app.parchment.router.Route

@Composable
fun OAuthConsent(route: Route.OAuthConsent) = PagePlaceholder(
    stringResource(R.string.oauth_consent_title, route.query["client_id"] ?: stringResource(R.string.app_name)),
    route,
)
