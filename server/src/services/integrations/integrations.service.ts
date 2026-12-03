import { availableIntegrations } from './core/integration-definitions'
import { db } from '../../db'
import { eq, and, isNull } from 'drizzle-orm'
import { generateId } from '../../lib/id'
import {
  integrations,
  IntegrationRecord,
  IntegrationRow,
  IntegrationScheme,
} from '../../schema/integrations.schema'
import { encryptedUserBlobs } from '../../schema/personal-blobs.schema'
import {
  IntegrationCapability,
  IntegrationDefinition,
  IntegrationId,
  IntegrationTestResult,
} from '../../types/integration.types'
import { integrationManager } from '.'
import { users } from '../../schema/users.schema'
import {
  encryptIntegrationConfig,
  decryptIntegrationConfig,
} from './core/integration-encryption'
import { logger, logError } from '../../lib/logger'
import { getPersonalBlobsByTypePrefix } from '../user/personal-blob.service'

// Personal-blob type namespace for user-e2ee integration configs.
// Shape: 'integration-config:<integrationId>' — e.g. 'integration-config:dawarich'.
export const INTEGRATION_CONFIG_BLOB_PREFIX = 'integration-config:'
export const integrationConfigBlobType = (integrationId: string) =>
  `${INTEGRATION_CONFIG_BLOB_PREFIX}${integrationId}`

/** A request the caller can fix; its message is safe to show them. */
export class IntegrationRequestError extends Error {
  constructor(message: string) {
    super(message)
    this.name = 'IntegrationRequestError'
  }
}

/**
 * Thrown when a create would violate the (userId, integrationId, scheme)
 * uniqueness constraint. The controller maps this to HTTP 409.
 */
export class IntegrationSchemeConflictError extends Error {
  readonly integrationId: string
  readonly scheme: IntegrationScheme
  constructor(integrationId: string, scheme: IntegrationScheme) {
    super(
      `Integration ${integrationId} is already configured with scheme ${scheme}`,
    )
    this.name = 'IntegrationSchemeConflictError'
    this.integrationId = integrationId
    this.scheme = scheme
  }
}

/**
 * Background retry for system integrations that failed their startup connection
 * test — most often barrelman. It can be warming up during a co-restart (a few
 * seconds) OR genuinely down for an extended period; either way we must re-init
 * it whenever it comes back, because `initializeWithTest` throws on a failed
 * test and leaves the integration OUT of the cache entirely — so search/transit
 * stay dark until it re-initializes.
 *
 * Exponential backoff (10s → capped at 5min), retried indefinitely rather than
 * abandoned after a fixed budget: a bounded budget meant a longer-than-a-minute
 * outage left the dependency excluded until a manual server restart. The cost of
 * retrying forever is one connection test per failed integration per ≤5min —
 * negligible — and each stops the moment it initializes.
 */
async function retrySystemIntegrations(
  failed: IntegrationRecord[],
  attempt = 1,
): Promise<void> {
  if (failed.length === 0) return

  const BASE_MS = 10_000
  const MAX_DELAY_MS = 5 * 60_000
  const delay = Math.min(BASE_MS * 2 ** (attempt - 1), MAX_DELAY_MS)
  await new Promise((resolve) => setTimeout(resolve, delay))

  const stillFailing: IntegrationRecord[] = []
  await Promise.allSettled(
    failed.map(async (integration) => {
      try {
        await integrationManager.initializeIntegration(undefined, integration)
        logger.debug(
          `Recovered system integration: ${integration.integrationId}`,
        )
      } catch {
        stillFailing.push(integration)
      }
    }),
  )

  if (stillFailing.length > 0) {
    void retrySystemIntegrations(stillFailing, attempt + 1)
  }
}

/**
 * Reconcile stored capabilities for system integrations with the capabilities
 * the code now declares. System integrations are code-defined (not user-tuned),
 * so when a new capability is added to an integration's `capabilityIds` (e.g.
 * brandCatalog on Barrelman), append it as active — mirroring create-time
 * behavior where all capabilityIds start active. Never removes capabilities an
 * operator may have disabled. Persists to the DB and mutates the in-memory
 * records so this startup uses the updated set. Resolves the long-standing TODO
 * in getConfiguredIntegrations.
 */
async function reconcileSystemCapabilities(
  records: IntegrationRecord[],
): Promise<void> {
  for (const record of records) {
    const codeCaps = integrationManager.getIntegrationCapabilities(
      record.integrationId,
    )
    if (codeCaps.length === 0) continue
    const existing = new Set(record.capabilities.map((c) => c.id))
    const missing = codeCaps.filter((id) => !existing.has(id))
    if (missing.length === 0) continue

    const merged = [
      ...record.capabilities,
      ...missing.map((id) => ({ id, active: true })),
    ]
    try {
      await db
        .update(integrations)
        .set({ capabilities: JSON.stringify(merged), updatedAt: new Date() })
        .where(eq(integrations.id, record.id))
      record.capabilities = merged // reflect in-memory for this startup
      logger.debug(
        `[integrations] Added new capabilit${missing.length === 1 ? 'y' : 'ies'} to ${record.integrationId}: ${missing.join(', ')}`,
      )
    } catch (err) {
      logError(
        `Failed to reconcile capabilities for ${record.integrationId}`,
        err,
      )
    }
  }
}

export async function initializeIntegrations() {
  logger.debug('Initializing integrations on server startup...')

  try {
    // Get system-wide integrations first (where userId is null)
    const systemIntegrations = await getConfiguredIntegrations()
    // Backfill any capabilities added in code since these records were created.
    await reconcileSystemCapabilities(systemIntegrations)
    logger.debug(`Found ${systemIntegrations.length} system integrations`)
    logger.debug(
      { integrationIds: systemIntegrations.map((i) => i.integrationId) },
      'System integrations',
    )

    // Initialize system integrations in parallel
    const systemResults = await Promise.allSettled(
      systemIntegrations.map((integration) => {
        logger.debug(
          `Initializing system integration: ${integration.integrationId}`,
        )
        return integrationManager.initializeIntegration(undefined, integration)
      }),
    )
    for (let i = 0; i < systemResults.length; i++) {
      const result = systemResults[i]
      if (result.status === 'rejected') {
        logError(
          `Failed to initialize system integration ${systemIntegrations[i].integrationId}`,
          result.reason,
        )
      }
    }

    // Retry the failures in the background (non-blocking) — barrelman in
    // particular can still be warming up during a co-restart, and its
    // connection test fails until it's ready. Recovering here avoids the
    // transit-goes-dark-until-manual-restart trap.
    const failedSystem = systemIntegrations.filter(
      (_, i) => systemResults[i].status === 'rejected',
    )
    if (failedSystem.length > 0) {
      void retrySystemIntegrations(failedSystem)
    }

    // Get all users
    const allUsers = await db.select().from(users)
    logger.debug(`Found ${allUsers.length} users`)

    // Initialize user-specific integrations in parallel
    const userResults = await Promise.allSettled(
      allUsers.map(async (user) => {
        const userIntegrations = await getConfiguredIntegrations(user.id)
        // user-e2ee configs aren't visible server-side; there's no adapter
        // to initialize. They hydrate in the client store on sign-in.
        const serverKeyIntegrations = userIntegrations.filter(
          (i) => i.scheme === 'server-key',
        )
        logger.debug(
          `Found ${serverKeyIntegrations.length} server-key integrations for user ${user.id}` +
            (userIntegrations.length !== serverKeyIntegrations.length
              ? ` (+${userIntegrations.length - serverKeyIntegrations.length} user-e2ee skipped)`
              : ''),
        )

        const results = await Promise.allSettled(
          serverKeyIntegrations.map((integration) => {
            logger.debug(
              `Initializing user integration: ${integration.integrationId} for user ${user.id}`,
            )
            return integrationManager.initializeIntegration(
              user.id,
              integration,
            )
          }),
        )
        for (let i = 0; i < results.length; i++) {
          const result = results[i]
          if (result.status === 'rejected') {
            logError(
              `Failed to initialize integration ${serverKeyIntegrations[i].integrationId} for user ${user.id}`,
              result.reason,
            )
          }
        }
      }),
    )
    for (let i = 0; i < userResults.length; i++) {
      const result = userResults[i]
      if (result.status === 'rejected') {
        logError(
          `Failed to get integrations for user ${allUsers[i].id}`,
          result.reason,
        )
      }
    }

    logger.debug('Integration initialization completed')
  } catch (error) {
    logError('Failed to initialize integrations', error)
    throw error
  }
}

// Helper functions

// Track integration-ids we've already warned about this process so startup
// logs don't repeat the same "unreadable row" error per row.
const unreadableRowsWarned = new Set<string>()

function warnUnreadableIntegration(row: IntegrationRow): void {
  const key = row.id
  if (unreadableRowsWarned.has(key)) return
  unreadableRowsWarned.add(key)
  logger.warn(
    {
      integrationId: row.integrationId,
      id: row.id,
      keyVersion: row.configKeyVersion,
    },
    'Integration config is unreadable — encrypted under a key the server ' +
      'no longer has. Usually means PARCHMENT_INTEGRATION_ENCRYPTION_KEY ' +
      'changed or was ephemeral. Delete the row (DELETE FROM integrations ' +
      'WHERE id = …) and reconfigure through the UI.',
  )
}

/**
 * Decrypt a raw DB row's config ciphertext + parse capabilities into an
 * in-memory `IntegrationRecord` with cleartext config.
 *
 * The DB column stores ciphertext only; this function is the single read-
 * path choke point. The returned `config` must NEVER be persisted or
 * logged — it holds third-party credentials.
 *
 * Returns null if the row cannot be decrypted (e.g., the encryption key
 * changed). Callers that just wrote the row (create/update) should treat
 * null as an invariant violation; read-path callers filter nulls out.
 */
export function parseIntegrationData(
  row: IntegrationRow,
): IntegrationRecord | null {
  // For user-e2ee rows the server never sees cleartext. The config lives in
  // encrypted_user_blobs and is decrypted client-side. We return `config: {}`
  // here; the controller attaches `encryptedConfig` for the client.
  let cleanedConfig: Record<string, any>
  if (row.scheme === 'user-e2ee') {
    cleanedConfig = {}
  } else {
    let config: Record<string, any>
    try {
      config = decryptIntegrationConfig({
        ciphertext: row.configCiphertext!,
        nonce: row.configNonce!,
        keyVersion: row.configKeyVersion,
      }) as Record<string, any>
    } catch {
      warnUnreadableIntegration(row)
      return null
    }
    cleanedConfig = cleanConfig(config)
  }

  let capabilities: IntegrationCapability[]
  try {
    capabilities = JSON.parse(row.capabilities)
  } catch (error) {
    logger.error(
      { integrationId: row.integrationId, id: row.id, err: error },
      'Failed to parse integration capabilities',
    )
    capabilities = []
  }

  return {
    id: row.id,
    userId: row.userId,
    integrationId: row.integrationId as IntegrationId,
    scheme: row.scheme,
    capabilities,
    config: cleanedConfig,
    createdAt: row.createdAt,
    updatedAt: row.updatedAt,
  }
}

function cleanConfig(config: Record<string, any>): Record<string, any> {
  const cleanedConfig = { ...config }

  // Remove capabilities from config
  if (cleanedConfig.capabilities) {
    delete cleanedConfig.capabilities
  }

  // Flatten nested config objects
  if (cleanedConfig.config && typeof cleanedConfig.config === 'object') {
    Object.assign(cleanedConfig, cleanedConfig.config)
    delete cleanedConfig.config
  }

  return cleanedConfig
}

// Service functions
export async function getConfiguredIntegrations(
  userId?: string,
): Promise<IntegrationRecord[]> {
  let userIntegrations

  if (!userId) {
    // Get system-wide integrations (where userId is null)
    userIntegrations = await db
      .select()
      .from(integrations)
      .where(isNull(integrations.userId))
  } else {
    // Get user-specific integrations
    userIntegrations = await db
      .select()
      .from(integrations)
      .where(eq(integrations.userId, userId))
  }

  // Filter out unreadable rows (e.g. encryption key changed) so callers
  // never see half-initialized records. The dropped rows are already
  // logged by parseIntegrationData via warnUnreadableIntegration.
  const records = userIntegrations
    .map(parseIntegrationData)
    .filter((r): r is IntegrationRecord => r !== null)

  // For user-e2ee rows, attach the encrypted blob in one batched fetch so the
  // client can decrypt it locally. Only runs when the caller is authenticated
  // (system-scope fetches don't have a user to look up blobs for).
  if (userId && records.some((r) => r.scheme === 'user-e2ee')) {
    const blobs = await getPersonalBlobsByTypePrefix(
      userId,
      INTEGRATION_CONFIG_BLOB_PREFIX,
    )
    const byType = new Map(blobs.map((b) => [b.blobType, b.encryptedBlob]))
    for (const rec of records) {
      if (rec.scheme !== 'user-e2ee') continue
      const blobType = integrationConfigBlobType(rec.integrationId)
      const ciphertext = byType.get(blobType)
      if (ciphertext) rec.encryptedConfig = ciphertext
    }
  }

  return records
}

export async function getAvailableIntegrations(): Promise<
  IntegrationDefinition[]
> {
  return availableIntegrations
}

export { extractPublicConfig } from '../../lib/integrations/public-config'

export async function getIntegration(
  id: string,
  userId?: string,
): Promise<IntegrationRecord | null> {
  let result

  if (userId) {
    result = await db
      .select()
      .from(integrations)
      .where(and(eq(integrations.id, id), eq(integrations.userId, userId)))

    if (result.length === 0) {
      // If not found, check for system-wide integration
      result = await db
        .select()
        .from(integrations)
        .where(and(eq(integrations.id, id), isNull(integrations.userId)))
    }
  } else {
    result = await db
      .select()
      .from(integrations)
      .where(and(eq(integrations.id, id), isNull(integrations.userId)))
  }

  if (result.length === 0) {
    return null
  }

  return parseIntegrationData(result[0])
}

export async function createIntegration(
  userId: string | undefined,
  integrationId: IntegrationId,
  config: Record<string, any>,
  customCapabilities?: IntegrationCapability[],
  scheme: IntegrationScheme = 'server-key',
): Promise<IntegrationRecord> {
  const integrationDef = availableIntegrations.find(
    (integration) => integration.id === integrationId,
  )

  if (!integrationDef) {
    throw new IntegrationRequestError(`Integration with ID ${integrationId} not found`)
  }

  const supportedSchemes: IntegrationScheme[] =
    integrationDef.supportedSchemes ?? ['server-key']
  if (!supportedSchemes.includes(scheme)) {
    throw new IntegrationRequestError(
      `Integration ${integrationId} does not support scheme ${scheme}`,
    )
  }

  if (scheme === 'user-e2ee') {
    if (!userId) {
      throw new IntegrationRequestError(
        'Scheme user-e2ee requires a user — system-scope integrations must use server-key',
      )
    }
    if (config && Object.keys(config).length > 0) {
      // Server never sees e2ee config. The client posts the metadata row, then
      // uploads the encrypted blob via PUT /me/blobs/integration-config:<id>.
      throw new IntegrationRequestError(
        'Scheme user-e2ee must be created with no config — post the encrypted blob separately',
      )
    }
  }

  // Only server-key creates run through the connection-test path. E2EE configs
  // aren't visible server-side; the client handles validation before saving.
  if (scheme === 'server-key') {
    const testResult = await integrationManager.testIntegration(
      integrationId,
      config,
    )
    if (!testResult.success) {
      throw new IntegrationRequestError(
        testResult.message || `Failed to test integration: ${integrationId}`,
      )
    }
  }

  const capabilities =
    customCapabilities ||
    integrationDef.capabilities.map((id) => ({
      id,
      active: true,
    }))

  const values: any = {
    id: generateId(),
    integrationId,
    scheme,
    capabilities: JSON.stringify(capabilities),
    createdAt: new Date(),
    updatedAt: new Date(),
  }

  if (scheme === 'server-key') {
    const cleanedConfig = cleanConfig(config)
    const encrypted = encryptIntegrationConfig(cleanedConfig)
    values.configCiphertext = encrypted.ciphertext
    values.configNonce = encrypted.nonce
    values.configKeyVersion = encrypted.keyVersion
  }
  // user-e2ee: configCiphertext/configNonce stay NULL; configKeyVersion keeps
  // its column default (1) and is meaningless for this scheme.

  if (userId) {
    values.userId = userId
  }

  let result
  try {
    result = await db.insert(integrations).values(values).returning()
  } catch (err: any) {
    // Postgres unique_violation = 23505. Postgres.js surfaces it on .code;
    // drizzle may wrap via .cause depending on the driver. Check both.
    const code = err?.code ?? err?.cause?.code
    if (code === '23505') {
      throw new IntegrationSchemeConflictError(integrationId, scheme)
    }
    throw err
  }

  const newIntegration = parseIntegrationData(result[0])
  if (!newIntegration) {
    // We just wrote this row — if decrypt fails, the KMS key is gone mid-flight.
    throw new Error(
      'Integration written but could not be decrypted — check that PARCHMENT_INTEGRATION_ENCRYPTION_KEY is stable',
    )
  }

  // Only server-key rows feed the adapter cache; e2ee configs aren't visible
  // server-side and have no adapter to initialize.
  if (scheme === 'server-key') {
    await integrationManager.initializeIntegration(userId, newIntegration)
  }

  return newIntegration
}

export async function updateIntegration(
  id: string,
  userId: string | undefined,
  updates: {
    config?: Record<string, any>
    capabilities?: IntegrationCapability[]
  },
): Promise<IntegrationRecord> {
  const currentIntegration = await getIntegration(id, userId)

  if (!currentIntegration) {
    throw new IntegrationRequestError('Integration not found')
  }

  const updateData: Record<string, any> = {
    updatedAt: new Date(),
  }

  if (updates.config) {
    if (currentIntegration.scheme === 'user-e2ee') {
      // E2EE configs are re-encrypted on the client and uploaded via
      // PUT /me/blobs/integration-config:<id>. The integrations row holds
      // only metadata; config updates through this endpoint would fan out
      // into two writes the server can't keep consistent.
      throw new IntegrationRequestError(
        'Scheme user-e2ee configs must be updated via PUT /me/blobs',
      )
    }

    const testResult = await integrationManager.testIntegration(
      currentIntegration.integrationId,
      updates.config,
    )

    if (!testResult.success) {
      throw new IntegrationRequestError(
        testResult.message || 'Failed to test updated configuration',
      )
    }

    const encrypted = encryptIntegrationConfig(cleanConfig(updates.config))
    updateData.configCiphertext = encrypted.ciphertext
    updateData.configNonce = encrypted.nonce
    updateData.configKeyVersion = encrypted.keyVersion
  }

  if (updates.capabilities) {
    updateData.capabilities = JSON.stringify(updates.capabilities)
  }

  if (Object.keys(updateData).length <= 1) {
    throw new IntegrationRequestError('No updates provided')
  }

  let whereCondition
  if (userId) {
    whereCondition = and(
      eq(integrations.id, id),
      eq(integrations.userId, userId),
    )
  } else {
    whereCondition = and(eq(integrations.id, id), isNull(integrations.userId))
  }

  await db.update(integrations).set(updateData).where(whereCondition)

  const updatedIntegration = await getIntegration(id, userId)
  if (!updatedIntegration) {
    throw new Error('Failed to retrieve updated integration')
  }

  if (updatedIntegration.scheme === 'server-key') {
    await integrationManager.initializeIntegration(userId, updatedIntegration)
  }

  return updatedIntegration
}

/**
 * Find all configured integrations that depend on the given integration ID
 * via `requiresSystemIntegration`. Returns records across all users.
 */
export async function getDependentIntegrations(
  integrationId: IntegrationId,
): Promise<IntegrationRecord[]> {
  // Find definitions that depend on this integration
  const dependentDefinitions = availableIntegrations.filter(
    (def) => def.requiresSystemIntegration === integrationId,
  )
  if (dependentDefinitions.length === 0) return []

  const dependentIds = dependentDefinitions.map((def) => def.id)

  // Find all configured instances of those dependent definitions
  const allIntegrations = await db.select().from(integrations)
  return allIntegrations
    .filter((record) =>
      dependentIds.includes(record.integrationId as IntegrationId),
    )
    .map(parseIntegrationData)
    .filter((r): r is IntegrationRecord => r !== null)
}

export async function deleteIntegration(
  id: string,
  userId?: string,
): Promise<void> {
  // Build the where condition based on userId
  let whereCondition
  if (userId) {
    whereCondition = and(
      eq(integrations.id, id),
      eq(integrations.userId, userId),
    )
  } else {
    whereCondition = and(eq(integrations.id, id), isNull(integrations.userId))
  }

  const result = await db.select().from(integrations).where(whereCondition)

  if (result.length === 0) {
    throw new IntegrationRequestError(`Integration with ID ${id} not found`)
  }

  const row = result[0]
  // `record` may be null if the row can't be decrypted — that's fine, we're
  // about to delete it. Fall back to the raw integrationId from the row.
  const record = parseIntegrationData(row)
  const integrationIdForCascade = (record?.integrationId ??
    row.integrationId) as IntegrationId

  // Cascade-delete dependent integrations (e.g. user OSM accounts when
  // the system OSM integration is removed)
  const dependents = await getDependentIntegrations(integrationIdForCascade)
  for (const dep of dependents) {
    await db.delete(integrations).where(eq(integrations.id, dep.id))
    integrationManager.removeIntegration(dep.userId ?? undefined, dep.id)
  }

  if (row.scheme === 'user-e2ee' && row.userId) {
    // Atomically clear both the metadata row and the personal-blob ciphertext.
    // A partial delete would leave an orphan blob only the client could GC.
    const blobType = integrationConfigBlobType(row.integrationId)
    await db.transaction(async (tx) => {
      await tx.delete(integrations).where(whereCondition!)
      await tx
        .delete(encryptedUserBlobs)
        .where(
          and(
            eq(encryptedUserBlobs.userId, row.userId!),
            eq(encryptedUserBlobs.blobType, blobType),
          ),
        )
    })
  } else {
    await db.delete(integrations).where(whereCondition)
  }

  integrationManager.removeIntegration(userId, id)
}

/**
 * Remove every row this user holds for one integration, readable or not.
 *
 * Reconnecting an OAuth account has to clear the old row to satisfy the
 * (user, integration, scheme) unique index, and a row encrypted under a
 * retired key never reaches `getConfiguredIntegrations` — so a caller that
 * looks there sees nothing to delete and then collides on insert.
 */
export async function deleteUserIntegrations(
  userId: string,
  integrationId: IntegrationId,
): Promise<number> {
  const rows = await db
    .select({ id: integrations.id })
    .from(integrations)
    .where(
      and(
        eq(integrations.userId, userId),
        eq(integrations.integrationId, integrationId),
      ),
    )

  for (const row of rows) await deleteIntegration(row.id, userId)
  return rows.length
}

export async function testIntegrationConfig(
  integrationId: IntegrationId,
  config: Record<string, any>,
): Promise<IntegrationTestResult> {
  return integrationManager.testIntegration(integrationId, config)
}

export function getIntegrationDefinition(
  integrationId: IntegrationId,
): IntegrationDefinition | undefined {
  return availableIntegrations.find((i) => i.id === integrationId)
}
