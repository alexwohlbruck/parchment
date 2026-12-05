import type { IntegrationId } from '../../../types/integration.enums'

/**
 * A provider call that failed, as opposed to one that found nothing: search,
 * place and geocoding capabilities throw this, and answer `[]` or `null` only
 * when the provider had no match.
 */
export class IntegrationFailureError extends Error {
  constructor(
    readonly integrationId: IntegrationId,
    readonly operation: string,
    cause: unknown,
  ) {
    super(`${integrationId} ${operation} failed: ${cause instanceof Error ? cause.message : String(cause)}`, { cause })
    this.name = 'IntegrationFailureError'
  }
}
