import type { IntegrationDefinition } from '../../types/integration.types'

/**
 * Extract only the public fields from an integration's config,
 * based on the `publicFields` list in its definition.
 * If the definition provides a `resolvePublicConfig` callback,
 * it takes precedence over the raw field list.
 * Returns an empty object when the definition has no public fields.
 */
export function extractPublicConfig(
  config: Record<string, any>,
  definition: IntegrationDefinition | undefined,
): Record<string, any> {
  if (!definition) return {}

  // Use custom resolver if provided
  if (definition.resolvePublicConfig) {
    return definition.resolvePublicConfig(config)
  }

  if (!definition.publicFields?.length) return {}
  const result: Record<string, any> = {}
  for (const key of definition.publicFields) {
    if (key in config) {
      result[key] = config[key]
    }
  }
  return result
}
