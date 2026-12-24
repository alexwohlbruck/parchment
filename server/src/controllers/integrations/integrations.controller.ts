import { Elysia, t } from 'elysia'
import {
  getIntegration,
  createIntegration,
  updateIntegration,
  deleteIntegration,
  testIntegrationConfig,
  IntegrationRequestError,
  getConfiguredIntegrations,
  getAvailableIntegrations,
  getIntegrationDefinition,
  extractPublicConfig,
  getDependentIntegrations,
  IntegrationSchemeConflictError,
} from '../../services/integrations/integrations.service'
import {
  IntegrationId,
  IntegrationCapabilityId,
  IntegrationCapability,
  IntegrationScope,
  IntegrationScheme,
  ConfiguredIntegrationDto,
  IntegrationRecord,
} from '../../types/integration.types'
import { requireAuth, getSession } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { hasPermission } from '../../services/auth/auth.service'
import { getPermissions } from '../../services/auth/permissions.service'
import { logger } from '../../lib/logger'
import { listOpenRouterModels } from '../../services/integrations/openrouter/openrouter-models.service'
import { canWriteRecord, canWriteScope, resolveCreateScope } from '../../lib/integrations/integration-scope'
import { refreshObservability } from '../../services/integrations/observability.service'
import { i18nPlugin } from '../../middleware/i18n.middleware'
import { publish } from '../../services/realtime/event-bus.service'
import { NO_CONTENT } from '../../types/api-response.types'

// Other devices of the same user refetch on this; system-scoped rows have no
// single owner to notify, so they rely on the next fetch.
function emitIntegrationUpdated(
  userId: string | null | undefined,
  integrationId: string,
): void {
  if (!userId) return
  publish(
    'integration:updated',
    { integrationId },
    { localUserIds: [userId], remoteHandles: [] },
  )
}

/**
 * Public routes live on their own instance. `.use(requireAuth)` mutates the
 * instance in place and applies to routes declared BEFORE it as well, so a
 * public route and a guarded one cannot share one instance — the two are
 * merged at the bottom of this file.
 */
const publicApi = new Elysia({ prefix: '/integrations' })

/** Everything that requires an authenticated session. */
const app = new Elysia({ prefix: '/integrations' })
  .use(i18nPlugin)
  .use(requireAuth)

/**
 * GET /integrations/configured
 *
 * Public endpoint (no auth required).
 * Returns configured integrations the caller has permission to see,
 * with only publicly-marked config fields.
 *
 * - Unauthenticated: system integrations with public config fields only
 * - Authenticated: system integrations (always) + user integrations,
 *   all with public config fields only. Everyone sees their own user integrations.
 */
publicApi.use(getSession).get(
  '/configured',
  async ({ user }) => {
    const { integrationManager } = await import('../../services/integrations')

    // Build the public-facing view of one integration row. Shared between the
    // system and user branches — the only difference is that user rows carry
    // userId + (for user-e2ee) the opaque encryptedConfig envelope.
    const toDto = (
      integration: IntegrationRecord,
      includeUserFields: boolean,
    ): ConfiguredIntegrationDto => {
      const definition = getIntegrationDefinition(integration.integrationId)
      const publicConfig = extractPublicConfig(
        (integration.config || {}) as Record<string, any>,
        definition,
      )
      const instance =
        integrationManager.getCachedIntegrationInstance(integration)
      const capabilities: Partial<Record<IntegrationCapabilityId, object>> =
        instance?.capabilities ?? {}
      const enhancedCapabilities = integration.capabilities.map((cap) => {
        const capability = capabilities[cap.id]
        const metadata =
          capability && 'metadata' in capability ? capability.metadata : null
        return { ...cap, metadata: metadata ?? null }
      })

      const dto: ConfiguredIntegrationDto = {
        id: integration.id,
        integrationId: integration.integrationId,
        scheme: integration.scheme,
        config: publicConfig,
        capabilities: enhancedCapabilities,
        name: definition?.name,
      }
      if (includeUserFields) {
        dto.userId = integration.userId
        // user-e2ee rows carry the client-encrypted config as an opaque
        // envelope; the client decrypts it locally on hydrate.
        dto.encryptedConfig = integration.encryptedConfig
      }
      return dto
    }

    // Always include system integrations with public fields.
    const systemIntegrations = await getConfiguredIntegrations()
    const result: ConfiguredIntegrationDto[] = systemIntegrations.map((i) =>
      toDto(i, false),
    )

    if (user) {
      for (const integration of await getConfiguredIntegrations(user.id)) {
        result.push(toDto(integration, true))
      }
    }

    return result
  },
  {
    detail: {
      tags: ['Integrations'],
      summary:
        'Get configured integrations with public config fields only',
    },
  },
)

/**
 * GET /integrations/available
 *
 * Returns integration definitions the user has permission to see in the
 * settings UI. User integrations require INTEGRATIONS_READ_USER,
 * system integrations require INTEGRATIONS_READ_SYSTEM.
 */
app.get(
  '/available',
  async ({ user }) => {
    const userPermissions = await getPermissions(user.id)
    const canReadUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_READ_USER,
    )
    const canReadSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_READ_SYSTEM,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    const allAvailableIntegrations = await getAvailableIntegrations()

    // Get configured integrations to check what's already set up
    const configuredIntegrations = await getConfiguredIntegrations()
    const configuredIntegrationIds = new Set(
      configuredIntegrations.map((integration) => integration.integrationId),
    )

    // Filter integrations based on user permissions and scope
    const filteredIntegrations = allAvailableIntegrations.filter(
      (integration) => {
        // Hide integrations whose system prerequisite isn't configured
        if (
          integration.requiresSystemIntegration &&
          !configuredIntegrationIds.has(integration.requiresSystemIntegration)
        ) {
          return false
        }

        const systemVisible =
          integration.scope.includes(IntegrationScope.SYSTEM) &&
          (configuredIntegrationIds.has(integration.id) ? canReadSystem : canWriteSystem)
        const userVisible =
          integration.scope.includes(IntegrationScope.USER) && canReadUser
        return systemVisible || userVisible
      },
    )

    return filteredIntegrations
  },
  {
    detail: {
      tags: ['Integrations'],
      summary: 'Get all available integrations (metadata only)',
    },
  },
)

app.get(
  '/openrouter/models',
  async ({ status }) => {
    try {
      return await listOpenRouterModels()
    } catch (error) {
      logger.warn({ error }, 'Could not list OpenRouter models')
      return status(502, { message: 'OpenRouter is unavailable' })
    }
  },
  {
    response: {
      200: t.Array(
        t.Object({
          id: t.String(),
          name: t.String(),
          provider: t.Optional(t.String()),
          inputPrice: t.Number({ description: 'USD per million input tokens' }),
          outputPrice: t.Number({ description: 'USD per million output tokens' }),
        }),
      ),
      502: t.Object({ message: t.String() }),
    },
    detail: {
      tags: ['Integrations'],
      summary: 'List OpenRouter models that can call tools',
      description: 'Newest first, without free, batch or retired variants. Cached for a day.',
    },
  },
)

/**
 * GET /integrations/:id
 *
 * Returns full config for a single integration. Requires the appropriate
 * write permission (write:user for user-scoped, write:system for system-scoped).
 */
app.get(
  '/:id',
  async ({ params: { id }, user, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    const integration = await getIntegration(id, user.id)
    if (!integration) {
      return status(404, { message: t('errors.notFound.integration') })
    }
    if (!getIntegrationDefinition(integration.integrationId)) {
      return status(404, { message: t('errors.notFound.integrationDefinition') })
    }

    if (!canWriteRecord(integration, user.id, { canWriteUser, canWriteSystem })) {
      return status(403, {
        message: t('errors.auth.insufficientPermissions'),
      })
    }

    // Return full config
    return integration
  },
  {
    params: t.Object({
      id: t.String(),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Get a specific integration with full config (requires write permission)',
    },
  },
)

/**
 * POST /integrations
 *
 * Create a new integration. Requires write permission for the
 * integration's scope (write:user or write:system).
 */
app.post(
  '/',
  async ({ body, user, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    const { integrationId, config, capabilities, scheme, scope: requestedScope } = body
    const effectiveScheme: IntegrationScheme =
      (scheme as IntegrationScheme | undefined) ?? 'server-key'

    // Verify the integration ID is valid
    const validId = Object.values(IntegrationId).includes(
      integrationId as IntegrationId,
    )
    if (!validId) {
      return status(400, { message: t('errors.integration.invalidId') })
    }

    // Get integration definition to check scope
    const definition = getIntegrationDefinition(integrationId as IntegrationId)
    if (!definition) {
      return status(400, {
        message: t('errors.notFound.integrationDefinition'),
      })
    }

    // Scheme must be one the definition opts into. Defaults to ['server-key']
    // for integrations that haven't declared supportedSchemes.
    const supportedSchemes = definition.supportedSchemes ?? ['server-key']
    if (!supportedSchemes.includes(effectiveScheme)) {
      return status(400, {
        message: t('errors.integration.unsupportedScheme'),
      })
    }

    const scope = resolveCreateScope(
      definition.scope,
      requestedScope as IntegrationScope | undefined,
    )
    if (!scope) {
      return status(400, { message: t('errors.integration.invalidScope') })
    }
    if (!canWriteScope(scope, { canWriteUser, canWriteSystem })) {
      return status(403, {
        message: t('errors.auth.insufficientPermissions'),
      })
    }

    // Enforce system prerequisite
    if (definition.requiresSystemIntegration) {
      const systemIntegrations = await getConfiguredIntegrations()
      const hasPrerequisite = systemIntegrations.some(
        (i) => i.integrationId === definition.requiresSystemIntegration,
      )
      if (!hasPrerequisite) {
        return status(400, {
          message: t('errors.integration.prerequisiteNotConfigured'),
        })
      }
    }

    try {
      const processedCapabilities = capabilities
        ? capabilities.map((cap) => ({
            id: cap.id as IntegrationCapabilityId,
            active: cap.active,
          }))
        : undefined

      const userId = scope === IntegrationScope.SYSTEM ? undefined : user.id

      const integration = await createIntegration(
        userId,
        integrationId as IntegrationId,
        config,
        processedCapabilities,
        effectiveScheme,
      )

      // Apply logging config live so the Axiom integration starts exporting
      // without a server restart.
      if (integrationId === IntegrationId.AXIOM) await refreshObservability()

      emitIntegrationUpdated(userId, integrationId)
      return integration
    } catch (err: unknown) {
      if (err instanceof IntegrationSchemeConflictError) {
        return status(409, {
          message: t('errors.integration.schemeAlreadyConfigured'),
        })
      }
      if (err instanceof IntegrationRequestError) {
        logger.warn({ err, integrationId }, 'createIntegration rejected')
        return status(400, { message: err.message })
      }
      logger.error({ err, integrationId }, 'createIntegration failed')
      return status(500, { message: t('errors.integration.createFailed') })
    }
  },
  {
    body: t.Object({
      integrationId: t.String(),
      // Config may be empty for scheme='user-e2ee' — the ciphertext lives in
      // the personal-blob channel and is uploaded separately by the client.
      config: t.Record(t.String(), t.Unknown()),
      capabilities: t.Optional(
        t.Array(
          t.Object({
            id: t.String(),
            active: t.Boolean(),
          }),
        ),
      ),
      scheme: t.Optional(t.String()),
      scope: t.Optional(
        t.Union([t.Literal(IntegrationScope.SYSTEM), t.Literal(IntegrationScope.USER)], {
          description:
            'For integrations offered at both scopes, whether this is the system-wide one or your own. Defaults to your own.',
        }),
      ),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Create a new integration',
    },
  },
)

/**
 * PUT /integrations/:id
 *
 * Update an integration. Requires write permission for the
 * integration's scope.
 */
app.put(
  '/:id',
  async ({ params: { id }, body, user, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    // At least one of config or capabilities must be provided
    if (!body.config && !body.capabilities) {
      return status(400, { message: t('errors.integration.noUpdates') })
    }

    try {
      // First, check if this is a system-wide integration
      const integration = await getIntegration(id, user.id)
      if (!integration) {
        return status(404, { message: t('errors.notFound.integration') })
      }

      if (!canWriteRecord(integration, user.id, { canWriteUser, canWriteSystem })) {
        return status(403, {
          message: t('errors.auth.insufficientPermissions'),
        })
      }

      const userId = integration.userId ?? undefined

      // Convert capabilities array if provided
      const updates = {
        config: body.config,
        capabilities: body.capabilities
          ? (body.capabilities.map((cap) => ({
              id: cap.id as IntegrationCapabilityId,
              active: cap.active,
            })) as IntegrationCapability[])
          : undefined,
      }

      const updatedIntegration = await updateIntegration(id, userId, updates)

      // Apply logging config live (enable/disable, token/dataset change) so the
      // Axiom integration takes effect without a server restart.
      if (integration.integrationId === IntegrationId.AXIOM) {
        await refreshObservability()
      }

      emitIntegrationUpdated(userId, integration.integrationId)
      return updatedIntegration
    } catch (err: unknown) {
      if (err instanceof IntegrationRequestError) {
        logger.warn({ err, id }, 'updateIntegration rejected')
        return status(400, { message: err.message })
      }
      logger.error({ err, id }, 'updateIntegration failed')
      return status(500, { message: t('errors.integration.updateFailed') })
    }
  },
  {
    params: t.Object({
      id: t.String(),
    }),
    body: t.Object({
      config: t.Optional(t.Record(t.String(), t.Unknown())),
      capabilities: t.Optional(
        t.Array(
          t.Object({
            id: t.String(),
            active: t.Boolean(),
          }),
        ),
      ),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Update an integration',
    },
  },
)

/**
 * GET /integrations/:id/dependents
 *
 * Returns a list of configured integrations that depend on this one
 * (via requiresSystemIntegration). Used by the frontend to warn users
 * before deleting a system integration that other integrations rely on.
 */
app.get(
  '/:id/dependents',
  async ({ params: { id }, user, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )

    // `getIntegration(id, user.id)` returns either the caller's own user
    // integration or a system integration — it never returns another user's
    // row. That gives us ownership-by-construction for the user-scope path.
    const integration = await getIntegration(id, user.id)
    if (!integration) {
      return status(404, { message: t('errors.notFound.integration') })
    }

    // Permission must match the row's actual scope. Without this, a regular
    // user with WRITE_USER could enumerate system-integration dependents,
    // leaking which users configured the dependent (e.g. OSM accounts).
    if (!canWriteRecord(integration, user.id, { canWriteUser, canWriteSystem })) {
      return status(403, {
        message: t('errors.auth.insufficientPermissions'),
      })
    }

    const dependents = await getDependentIntegrations(
      integration.integrationId as any,
    )

    // Deliberately omit `userId` — the client only renders the integration
    // name in a warning dialog; returning userIds would expose which users
    // have configured which dependent integrations.
    return dependents.map((dep) => {
      const definition = getIntegrationDefinition(dep.integrationId)
      return {
        id: dep.id,
        integrationId: dep.integrationId,
        name: definition?.name ?? dep.integrationId,
      }
    })
  },
  {
    params: t.Object({
      id: t.String(),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Get integrations that depend on this one',
    },
  },
)

/**
 * DELETE /integrations/:id
 *
 * Delete an integration. Requires write permission for the
 * integration's scope. Cascade-deletes dependent integrations.
 */
app.delete(
  '/:id',
  async ({ params: { id }, user, set, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    try {
      // First, check if this is a system-wide integration
      const integration = await getIntegration(id, user.id)
      if (!integration) {
        return status(404, { message: t('errors.notFound.integration') })
      }

      if (!canWriteRecord(integration, user.id, { canWriteUser, canWriteSystem })) {
        return status(403, {
          message: t('errors.auth.insufficientPermissions'),
        })
      }

      const userId = integration.userId ?? undefined

      await deleteIntegration(id, userId)

      // Stop live log export when the Axiom integration is removed.
      if (integration.integrationId === IntegrationId.AXIOM) {
        await refreshObservability()
      }

      emitIntegrationUpdated(userId, integration.integrationId)
      set.status = 204
      return null
    } catch (err: unknown) {
      if (err instanceof IntegrationRequestError) {
        logger.warn({ err, id }, 'deleteIntegration rejected')
        return status(400, { message: err.message })
      }
      logger.error({ err, id }, 'deleteIntegration failed')
      return status(500, { message: t('errors.integration.deleteFailed') })
    }
  },
  {
    params: t.Object({
      id: t.String(),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Delete an integration',
      responses: { 204: NO_CONTENT },
    },
  },
)

/**
 * POST /integrations/test
 *
 * Test an integration configuration. Requires write permission for the
 * integration's scope.
 */
app.post(
  '/test',
  async ({ body, user, status, t }) => {
    const userPermissions = await getPermissions(user.id)
    const canWriteUser = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_USER,
    )
    const canWriteSystem = hasPermission(
      userPermissions,
      PermissionId.INTEGRATIONS_WRITE_SYSTEM,
    )

    const { integrationId, config } = body

    // Verify the integration ID is valid
    const validId = Object.values(IntegrationId).includes(
      integrationId as IntegrationId,
    )
    if (!validId) {
      return status(400, { message: t('errors.integration.invalidId') })
    }

    // Get integration definition to check scope
    const definition = getIntegrationDefinition(integrationId as IntegrationId)
    if (!definition) {
      return status(400, {
        message: t('errors.notFound.integrationDefinition'),
      })
    }

    // Check permissions based on integration scope
    if (!definition.scope.some((scope) => canWriteScope(scope, { canWriteUser, canWriteSystem }))) {
      return status(403, {
        message: t('errors.auth.insufficientPermissions'),
      })
    }

    try {
      const result = await testIntegrationConfig(
        integrationId as IntegrationId,
        config,
      )
      return result
    } catch (err: unknown) {
      if (err instanceof IntegrationRequestError) {
        logger.warn({ err, integrationId }, 'testIntegrationConfig rejected')
        return status(400, { message: err.message })
      }
      logger.error({ err, integrationId }, 'testIntegrationConfig failed')
      return status(500, { message: t('errors.integration.testFailed') })
    }
  },
  {
    body: t.Object({
      integrationId: t.String(),
      config: t.Record(t.String(), t.Unknown()),
    }),
    detail: {
      tags: ['Integrations'],
      summary: 'Test an integration configuration',
    },
  },
)

export default new Elysia().use(publicApi).use(app)
