import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { integrationManager } from '../integrations'
import { IntegrationCapabilityId } from '../../types/integration.types'
import { MemoCache } from '../../lib/memo-cache'
import type { DependencyHealth, HealthStatus } from '../../lib/system/health-status'


const PROBE_TTL_MS = 30_000
const probes = new MemoCache<HealthStatus>({ max: 8, ttlMs: PROBE_TTL_MS })

async function probeDatabase(): Promise<HealthStatus> {
  try {
    await db.select().from(users).limit(1)
    return 'healthy'
  } catch {
    return 'unhealthy'
  }
}

/** Tests the first configured integration for a capability; none configured is degraded. */
async function probeCapability(capability: IntegrationCapabilityId): Promise<HealthStatus> {
  try {
    const [integration] = integrationManager.getConfiguredIntegrationsByCapability(capability)
    if (!integration) return 'degraded'
    const result = await integrationManager.testIntegration(integration.integrationId, integration.config)
    return result.success ? 'healthy' : 'degraded'
  } catch {
    return 'degraded'
  }
}

/** Each dependency's health, probed at most once per 30 s however often it is asked. */
export async function checkDependencies(): Promise<DependencyHealth> {
  const [database, geocoding, routing] = await Promise.all([
    probes.get('database', probeDatabase),
    probes.get('geocoding', () => probeCapability(IntegrationCapabilityId.GEOCODING)),
    probes.get('routing', () => probeCapability(IntegrationCapabilityId.ROUTING)),
  ])
  return { database, geocoding, routing }
}
