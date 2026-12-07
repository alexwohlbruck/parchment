package app.parchment.views.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.parchment.R
import app.parchment.components.placeholder.PagePlaceholder
import app.parchment.lib.i18n.t
import app.parchment.router.Route

@Composable
fun OAuthConsent(route: Route.OAuthConsent) = PagePlaceholder(
    t(R.string.oauthConsent__title, mapOf("name" to (route.query["client_id"] ?: stringResource(R.string.app_name)))),
    route,
)
