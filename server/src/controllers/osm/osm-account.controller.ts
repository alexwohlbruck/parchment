import { Elysia, t, status } from 'elysia'
import * as arctic from 'arctic'
import axios from 'axios'
import { eq, and } from 'drizzle-orm'
import { requireAuth } from '../../middleware/auth.middleware'
import { serverOrigin, clientOrigin } from '../../config/origins.config'
import { db } from '../../db'
import { tokens } from '../../schema/tokens.schema'
import {
  createIntegration,
  deleteUserIntegrations,
  updateIntegration,
  getConfiguredIntegrations,
} from '../../services/integrations/integrations.service'
import { IntegrationId } from '../../types/integration.types'
import { getOsmConfig, type OsmConfig } from '../../config/osm.config'
import { generateId } from '../../lib/id'
import { logError } from '../../lib/logger'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { NO_CONTENT } from '../../types/api-response.types'

const OSM_SCOPES = ['read_prefs', 'write_notes', 'write_api'] // read_prefs needed to fetch display name during OAuth callback

function getOsmClient() {
  const config = getOsmConfig()
  const redirectUri = config.redirectUri || `${serverOrigin}/integrations/osm/callback`

  return new arctic.OAuth2Client(
    config.clientId,
    config.clientSecret || null,
    redirectUri,
  )
}

type OauthResult = { status: 'connected' | 'error'; message?: string }

/**
 * Hand the OAuth result back to whoever asked for it.
 *
 * A browser is sent on to `/oauth/osm.html` on the *client* origin.
 * OpenStreetMap serves `Cross-Origin-Opener-Policy: same-origin`, so the popup
 * loses `window.opener` on the way through and can only report back from a
 * page that shares the app's origin.
 *
 * When the app calls this itself — the manual flow below, for setups whose
 * registered redirect URI isn't reachable — it asks for JSON instead.
 */
function oauthCallbackResponse(result: OauthResult, wantsJson: boolean) {
  if (wantsJson) return result

  const query = new URLSearchParams({ status: result.status })
  if (result.message) query.set('message', result.message)

  return new Response(null, {
    status: 302,
    headers: { Location: `${clientOrigin}/oauth/osm.html?${query}` },
  })
}

/**
 * The OAuth callback is a top-level browser navigation from openstreetmap.org,
 * so it cannot rely on a session — it identifies the user through the state
 * token instead. It lives on its own instance because `.use(requireAuth)`
 * mutates the instance in place and would otherwise guard it too, no matter
 * where the route is declared. The two are merged at the bottom of this file.
 */
const publicApi = new Elysia({ prefix: '/integrations/osm' }).use(i18nPlugin)

/** Everything that requires an authenticated session. */
const app = new Elysia({ prefix: '/integrations/osm' }).use(i18nPlugin)

/**
 * Whether the browser can be expected to come back here on its own.
 *
 * OSM sends the user to the redirect URI registered on the OAuth application,
 * which it will not vary per deployment. When that host isn't this server —
 * a branch preview, or local dev behind a `localhost` URI — the popup
 * dead-ends on an unreachable page and the code has to be handed over by hand.
 */
function needsManualCallback(config: OsmConfig): boolean {
  if (!config.redirectUri || !serverOrigin) return false
  try {
    return new URL(config.redirectUri).origin !== new URL(serverOrigin).origin
  } catch {
    return false
  }
}

/**
 * Initiate OSM OAuth2 authorization flow.
 * Returns the authorization URL to redirect the user to.
 */
app.use(requireAuth).get(
  '/authorize',
  async ({ user, status }) => {
    try {
      const client = getOsmClient()
      const state = arctic.generateState()

      // Store state → userId mapping with a 1-hour expiry (longer than the default
      // 15 minutes to accommodate the dev-mode manual callback workaround)
      // Clean up any existing OAuth state tokens for this user
      await db
        .delete(tokens)
        .where(and(eq(tokens.userId, user.id), eq(tokens.type, 'token')))

      await db.insert(tokens).values({
        id: generateId(),
        userId: user.id,
        type: 'token',
        value: state,
        ephemeral: true,
        expires: new Date(Date.now() + 60 * 60 * 1000), // 1 hour
      })

      const osmCfg = getOsmConfig()
      const url = client.createAuthorizationURL(
        osmCfg.authEndpoint,
        state,
        OSM_SCOPES,
      )

      return { url: url.toString(), manualCallback: needsManualCallback(osmCfg) }
    } catch (error: any) {
      logError('OSM OAuth2 authorize error', error)
      return status(500, { message: 'Failed to initiate OAuth2 flow' })
    }
  },
  {
    detail: {
      tags: ['Integrations', 'OAuth'],
      summary: 'Get OSM OAuth2 authorization URL',
    },
  },
)

/**
 * OAuth2 callback from OpenStreetMap. Reached either as a browser navigation
 * from the popup, or as a request from the app itself when the code had to be
 * handed over by hand.
 */
publicApi.get(
  '/callback',
  async ({ query, request, t }) => {
    const wantsJson = (request.headers.get('accept') ?? '').includes(
      'application/json',
    )
    const { code, state } = query

    if (!code || !state) {
      return oauthCallbackResponse(
        { status: 'error', message: t('errors.osm.missingCodeOrState') },
        wantsJson,
      )
    }

    try {
      // Look up the state token to find the associated user
      const matchingTokens = await db
        .select()
        .from(tokens)
        .where(and(eq(tokens.type, 'token'), eq(tokens.value, state)))

      if (matchingTokens.length === 0) {
        return oauthCallbackResponse(
          { status: 'error', message: t('errors.osm.invalidState') },
          wantsJson,
        )
      }

      const stateToken = matchingTokens[0]
      const userId = stateToken.userId

      // Check expiry
      if (stateToken.expires && new Date(stateToken.expires) < new Date()) {
        await db.delete(tokens).where(eq(tokens.id, stateToken.id))
        return oauthCallbackResponse(
          { status: 'error', message: t('errors.osm.authorizationExpired') },
          wantsJson,
        )
      }

      // Clean up the state token
      await db.delete(tokens).where(eq(tokens.id, stateToken.id))

      // Exchange authorization code for tokens
      const client = getOsmClient()
      const osmCfg = getOsmConfig()
      const oauthTokens = await client.validateAuthorizationCode(
        osmCfg.tokenEndpoint,
        code,
        null,
      )

      const accessToken = oauthTokens.accessToken()

      // Fetch OSM user details
      const userResponse = await axios.get(`${osmCfg.apiBase}/user/details.json`, {
        headers: {
          Authorization: `Bearer ${accessToken}`,
          Accept: 'application/json',
        },
      })

      const osmUser = userResponse.data?.user
      if (!osmUser) {
        return oauthCallbackResponse(
          { status: 'error', message: t('errors.osm.userDetailsFailed') },
          wantsJson,
        )
      }

      // Clear any previous connection before writing the new one. This goes
      // through the raw rows: an account connected under a retired encryption
      // key is invisible to getConfiguredIntegrations, and leaving it in place
      // makes every reconnect collide on the unique index.
      await deleteUserIntegrations(userId, IntegrationId.OPENSTREETMAP_ACCOUNT)

      // Create the integration record
      const config = {
        accessToken,
        osmUserId: osmUser.id,
        osmDisplayName: osmUser.display_name,
        osmProfileImageUrl: osmUser.img?.href,
        osmAccountCreated: osmUser.account_created,
        osmChangesetCount: osmUser.changesets?.count ?? 0,
        osmTraceCount: osmUser.traces?.count ?? 0,
      }

      await createIntegration(userId, IntegrationId.OPENSTREETMAP_ACCOUNT, config)

      return oauthCallbackResponse({ status: 'connected' }, wantsJson)
    } catch (error: any) {
      logError('OSM OAuth2 callback error', error)
      const message =
        error instanceof arctic.OAuth2RequestError
          ? `OAuth2 error: ${error.code}`
          : 'OAuth2 callback failed'
      return oauthCallbackResponse({ status: 'error', message }, wantsJson)
    }
  },
  {
    query: t.Object({
      code: t.Optional(t.String()),
      state: t.Optional(t.String()),
    }),
    detail: {
      tags: ['Integrations', 'OAuth'],
      summary: 'OSM OAuth2 callback',
    },
  },
)

/**
 * Fetch fresh OSM profile data and update the stored config.
 */
app.use(requireAuth).get(
  '/profile',
  async ({ user, status, t }) => {
    try {
      const userIntegrations = await getConfiguredIntegrations(user.id)
      const osmIntegration = userIntegrations.find(
        (i) => i.integrationId === IntegrationId.OPENSTREETMAP_ACCOUNT,
      )

      if (!osmIntegration) {
        return status(404, { message: t('errors.osm.integrationNotFound') })
      }

      const accessToken = (osmIntegration.config as any)?.accessToken
      if (!accessToken) {
        return status(400, { message: t('errors.osm.accessTokenMissing') })
      }

      const osmCfg = getOsmConfig()
      const userResponse = await axios.get(`${osmCfg.apiBase}/user/details.json`, {
        headers: {
          Authorization: `Bearer ${accessToken}`,
          Accept: 'application/json',
        },
      })

      const osmUser = userResponse.data?.user
      if (!osmUser) {
        return status(502, { message: t('errors.osm.userDetailsFailed') })
      }

      // Update stored config with fresh profile data
      const updatedConfig = {
        ...(osmIntegration.config as any),
        osmDisplayName: osmUser.display_name,
        osmProfileImageUrl: osmUser.img?.href,
        osmAccountCreated: osmUser.account_created,
        osmChangesetCount: osmUser.changesets?.count ?? 0,
        osmTraceCount: osmUser.traces?.count ?? 0,
      }

      await updateIntegration(osmIntegration.id, user.id, {
        config: updatedConfig,
      })

      return {
        osmUserId: osmUser.id,
        osmDisplayName: osmUser.display_name,
        osmProfileImageUrl: osmUser.img?.href,
        osmAccountCreated: osmUser.account_created,
        osmChangesetCount: osmUser.changesets?.count ?? 0,
        osmTraceCount: osmUser.traces?.count ?? 0,
      }
    } catch (error: any) {
      const errorStatus = error.response?.status
      if (errorStatus === 401) {
        return status(401, { message: t('errors.osm.accessTokenInvalid') })
      }
      logError('OSM profile refresh error', error)
      return status(500, { message: 'Failed to fetch OSM profile' })
    }
  },
  {
    detail: {
      tags: ['Integrations', 'OAuth'],
      summary: 'Get fresh OSM profile data',
    },
  },
)

/**
 * Disconnect the user's OSM account.
 */
app.use(requireAuth).post(
  '/disconnect',
  async ({ user, status, t }) => {
    try {
      const removed = await deleteUserIntegrations(
        user.id,
        IntegrationId.OPENSTREETMAP_ACCOUNT,
      )

      if (!removed) {
        return status(404, { message: t('errors.osm.integrationNotFound') })
      }

      return status(204)
    } catch (error: any) {
      logError('OSM disconnect error', error)
      return status(500, { message: 'Failed to disconnect OSM account' })
    }
  },
  {
    detail: {
      tags: ['Integrations', 'OAuth'],
      summary: 'Disconnect OSM account',
      responses: { 204: NO_CONTENT },
    },
  },
)

export default new Elysia().use(publicApi).use(app)
