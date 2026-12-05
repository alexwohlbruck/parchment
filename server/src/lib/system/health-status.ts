export type HealthStatus = 'healthy' | 'degraded' | 'unhealthy'

export interface DependencyHealth {
  database: HealthStatus
  geocoding: HealthStatus
  routing: HealthStatus
}

/** The worst status across dependencies. */
export function overallStatus(dependencies: DependencyHealth): HealthStatus {
  const statuses = Object.values(dependencies)
  if (statuses.includes('unhealthy')) return 'unhealthy'
  if (statuses.includes('degraded')) return 'degraded'
  return 'healthy'
}
