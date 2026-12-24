process.env.TZ = 'UTC'

import { getObservabilityConfig } from './services/integrations/observability.service'
import { initOtel, flushOtel } from './lib/otel'
import { Elysia } from 'elysia'
import { swagger } from '@elysiajs/swagger'
import { cors } from '@elysiajs/cors'
import { cors as corsConfig, swagger as swaggerConfig } from './config'
import { logger, logError } from './lib/logger'
import { loggerMiddleware } from './middleware/logger.middleware'
import {
  healthCheck as healthCheckController,
  auth as authController,
  user as userController,
  directions as directionsController,
  place as placeController,
  proxy as proxyController,
  rasterTiles as rasterTilesController,
  rasterPacks as rasterPacksController,
  transit as transitController,
  offline as offlineController,
  gbfs as gbfsController,
  isochrone as isochroneController,
  library as libraryController,
  integrations as integrationsController,
  search as searchController,
  geocoding as geocodingController,
  federation as federationController,
  friends as friendsController,
  sharing as sharingController,
  location as locationController,
  weather as weatherController,
  environment as environmentController,
  locationHistory as locationHistoryController,
  osmOAuth as osmOAuthController,
  osmEdit as osmEditController,
  notes as notesController,
  personalBlob as personalBlobController,
  wrappedMasterKeys as wrappedMasterKeysController,
  deviceTransfer as deviceTransferController,
  deviceWrapSecrets as deviceWrapSecretsController,
  publicController,
  linkPreview as linkPreviewController,
  realtime as realtimeController,
  data as dataController,
  subscription as subscriptionController,
  avatar as avatarController,
  files as filesController,
  vehicles as vehiclesController,
  feedback as feedbackController,
  speech as speechController,
  ask as askController,
  mcp as mcpController,
  accessTokens as accessTokensController,
  oauth as oauthController,
  deviceCodes as deviceCodesController,
  devices as devicesController,
  moderation as moderationController,
  engines as enginesController,
} from './controllers'
import { initializeIntegrations } from './services/integrations/integrations.service'
import { migrateLegacyAvatars } from './services/user/avatar.service'
import { startLocationRetentionSweep } from './services/location/location-sweep.service'
import { startInvitationSweep } from './services/friends/friend-invitations.service'
import { startPushTokenSweep } from './services/push/push-tokens.service'
import { startOnRequestHoldSweep } from './services/location/location-request.service'
import { clearProductCache } from './services/billing/polar.service'
import { bootstrapRealtime } from './services/realtime/bootstrap'
import { startSessionWatchdog } from './services/realtime/session-watchdog.service'
import { startListingSweeper } from './services/web-place/web-place-listings.service'
import { startDeviceTransferSweep } from './services/identity/device-transfer.service'
import { startDeviceCodeSweep } from './services/auth/device-code.service'
import { startAccountDeletionNoticeSweep } from './services/federation/account-deletion-notices.service'
import { apiRateLimit } from './middleware/rate-limit.middleware'
import { syncPermissionsAndRoles } from './seed/sync-permissions'
import { i18nPlugin } from './middleware/i18n.middleware'
import { translatorFor } from './lib/i18n/translate'
import { initializeOsmPresets } from './lib/osm/osm-presets'
import { getServerIdentity } from './lib/federation/server-identity'
import { assertIntegrationKeyConfigured } from './services/integrations/core/integration-encryption'

async function main() {
  // Fail loud at boot if crypto env vars are missing or invalid — an
  // ephemeral value picked up later silently is worse than a hard boot
  // failure. Both calls throw the same descriptive error the lazy paths
  // would have, just earlier.
  try {
    getServerIdentity()
    assertIntegrationKeyConfigured()
  } catch (error) {
    logger.error({ err: error }, 'Crypto env-var check failed at startup')
    process.exit(1)
  }

  try {
    const observabilityConfig = await getObservabilityConfig()
    await initOtel(observabilityConfig)
  } catch (error) {
    logger.error({ err: error }, 'Failed to initialize OpenTelemetry')
    process.exit(1)
  }

  // Capture top-level failures that never reach the request middleware so they
  // still land in Axiom. uncaughtException is fatal — flush the OTLP batch
  // before exiting so the record isn't lost in the buffer.
  process.on('uncaughtException', (error) => {
    logError('Uncaught exception', error, { fatal: true })
    flushOtel().finally(() => process.exit(1))
  })
  process.on('unhandledRejection', (reason) => {
    logError('Unhandled promise rejection', reason)
  })

  const app = new Elysia()

  app.use(loggerMiddleware)
  app.use(cors(corsConfig))
  app.use(apiRateLimit)
  app.use(swagger(swaggerConfig))
  app.use(i18nPlugin)

  app.use(healthCheckController)
  app.use(authController)
  app.use(userController)
  app.use(directionsController)
  app.use(placeController)
  app.use(proxyController)
  app.use(rasterTilesController)
  app.use(rasterPacksController)
  app.use(transitController)
  app.use(offlineController)
  app.use(gbfsController)
  app.use(isochroneController)
  app.use(libraryController)
  app.use(integrationsController)
  app.use(searchController)
  app.use(geocodingController)
  app.use(federationController)
  app.use(friendsController)
  app.use(sharingController)
  app.use(locationController)
  app.use(weatherController)
  app.use(environmentController)
  app.use(locationHistoryController)
  app.use(osmOAuthController)
  app.use(osmEditController)
  app.use(notesController)
  app.use(personalBlobController)
  app.use(wrappedMasterKeysController)
  app.use(deviceTransferController)
  app.use(deviceWrapSecretsController)
  app.use(publicController)
  app.use(linkPreviewController)
  app.use(realtimeController)
  app.use(dataController)
  app.use(subscriptionController)
  app.use(avatarController)
  app.use(filesController)
  app.use(vehiclesController)
  app.use(feedbackController)
  app.use(speechController)
  app.use(askController)
  app.use(mcpController)
  app.use(accessTokensController)
  app.use(oauthController)
  app.use(deviceCodesController)
  app.use(devicesController)
  app.use(moderationController)
  app.use(enginesController)

  // Wire realtime subscribers (local WS fanout, and — in Phase 4 —
  // federation forwarding). Must run before the first write path emits.
  bootstrapRealtime()

  app.onError(({ code, error, request }) => {
    const t = translatorFor(request)
    if (code === 'NOT_FOUND') {
      return new Response(
        JSON.stringify({ message: t('errors.server.endpointNotFound'), code }),
        { status: 404, headers: { 'Content-Type': 'application/json' } },
      )
    }
    logError('Request error', error, { code })
    return new Response(
      JSON.stringify({ message: t('errors.server.internal'), code }),
      { status: 500, headers: { 'Content-Type': 'application/json' } },
    )
  })

  // Listen on 0.0.0.0 in production/Docker so the server accepts external connections
  const hostname =
    process.env.NODE_ENV === 'production' || process.env.HOST === '0.0.0.0'
      ? '0.0.0.0'
      : process.env.HOST || 'localhost'
  const port = process.env.PORT || 5000

  app.listen({
    hostname,
    port,
  })

  logger.info(
    { hostname: app.server?.hostname, port: app.server?.port },
    'Server started',
  )

  startLocationRetentionSweep()
  startSessionWatchdog()
  startListingSweeper()
  startDeviceTransferSweep()
  startDeviceCodeSweep()
  startInvitationSweep()
  startPushTokenSweep()
  startOnRequestHoldSweep()
  startAccountDeletionNoticeSweep()

  try {
    clearProductCache()
    await syncPermissionsAndRoles()
    logger.info('Permissions and roles synced')
    initializeOsmPresets()
    await initializeIntegrations()
    logger.info('Integrations initialized')
    await migrateLegacyAvatars()
  } catch (error) {
    logError('Failed to initialize services', error)
  }
}

main().catch((err) => {
  logError('Unhandled error in main', err, { fatal: true })
  flushOtel().finally(() => process.exit(1))
})
