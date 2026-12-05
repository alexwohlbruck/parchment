import Elysia, { t } from 'elysia'
import { permissions } from '../../middleware/auth.middleware'
import { PermissionId } from '../../types/auth.types'
import { checkDependencies } from '../../services/system/health.service'
import { overallStatus } from '../../lib/system/health-status'

const packageJson = require('../../../package.json')

const STATUS_CODES = { healthy: 200, degraded: 207, unhealthy: 503 } as const

const liveness = new Elysia().get(
  '/',
  () => ({ status: 'ok' as const, version: packageJson.version as string }),
  {
    response: t.Object({ status: t.Literal('ok'), version: t.String() }),
    detail: {
      tags: ['Health'],
      summary: 'Liveness check',
      description: 'Answers as long as the server is running. Checks no dependencies; see `/health` for those.',
    },
  },
)

const dependencyHealth = new Elysia().use(permissions(PermissionId.SYSTEM_READ)).get(
  '/health',
  async ({ set }) => {
    const services = await checkDependencies()
    const status = overallStatus(services)
    set.status = STATUS_CODES[status]
    return {
      status,
      services,
      version: packageJson.version as string,
      timestamp: new Date().toISOString(),
      uptime: process.uptime(),
      memory: process.memoryUsage(),
      environment: process.env.NODE_ENV || 'unknown',
    }
  },
  {
    detail: {
      tags: ['Health'],
      summary: 'Dependency health',
      description:
        'The database, geocoding and routing, each probed at most every 30 seconds, plus process uptime and memory. ' +
        'Answers 200 when all are healthy, 207 when one is degraded and 503 when one is down. Requires `system:read`.',
    },
  },
)

export default new Elysia().use(liveness).use(dependencyHealth)
