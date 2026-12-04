import type {
  DefaultStatePatch,
  DefaultUserStateRow,
  Layer,
  LayerGroup,
} from '@/types/map.types'
import { LayerType, MapEngine } from '@/types/map.types'

/**
 * What a user is allowed to change about a default template. The definition
 * itself is read-only — it lives in `server/src/constants/default-layers` and
 * many of them carry app behaviour (transit stop clicks, the day/night
 * terminator, live friend positions) that hand-edited Mapbox layer JSON could
 * not express. Everything here is a *preference*, and preferences live in the
 * sidecar state rather than on the template.
 */
export const DEFAULT_LAYER_STATE_FIELDS = [
  'order',
  'enabled',
  'groupId',
  'showInLayerSelector',
] as const

export const DEFAULT_GROUP_STATE_FIELDS = [
  'order',
  'parentGroupId',
  'showInLayerSelector',
] as const

export function isTemplateId(id: string): boolean {
  return typeof id === 'string' && id.startsWith('default:')
}

/**
 * Narrow an update aimed at a default template down to the sidecar fields,
 * warning about anything the template won't accept.
 *
 * `visible` is dropped without a warning: visibility is ephemeral UI state and
 * flows through the localStorage override maps, never the sidecar.
 */
export function buildDefaultStatePatch(
  updates: Record<string, any>,
  allowedFields: readonly string[],
  templateId: string,
): DefaultStatePatch {
  const patch: Record<string, any> = {}
  for (const key of Object.keys(updates)) {
    if (allowedFields.includes(key)) {
      patch[key] = updates[key]
    } else if (key !== 'visible') {
      console.warn(
        `Cannot edit "${key}" on system layer ${templateId} — templates are read-only`,
      )
    }
  }
  return patch as DefaultStatePatch
}

// Stable placeholder timestamps for template-projected rows. We intentionally
// do NOT allocate `new Date()` per projection call — doing so produces a new
// string on every computed re-eval, which breaks downstream shallow-equality
// checks and can trigger spurious re-renders in watchers that depend on the
// projected layer/group identity.
const TEMPLATE_PLACEHOLDER_TIMESTAMP = '1970-01-01T00:00:00.000Z'

/**
 * Project a default layer template into a Layer object with user state
 * applied.
 */
export function projectTemplateLayer(
  template: any,
  state: DefaultUserStateRow | null,
  visibilityOverride: boolean | undefined,
): Layer {
  return {
    id: template.templateId,
    name: template.name,
    // `type` is the `LayerType` enum value carried straight from the
    // server template. Features like the street view control, transit
    // label fade, and friends handling all branch on this value, so we
    // must not normalize or downcast it to 'custom' here.
    type: template.type ?? LayerType.CUSTOM,
    engine: template.engine ?? [MapEngine.MAPBOX, MapEngine.MAPLIBRE],
    showInLayerSelector:
      state?.showInLayerSelector ?? template.showInLayerSelector,
    visible: visibilityOverride ?? state?.visible ?? template.visible,
    fadeBasemap: template.fadeBasemap ?? false,
    icon: template.icon ?? null,
    order: state?.order ?? template.order,
    groupId: state?.groupId !== undefined && state?.groupId !== null
      ? state.groupId
      : (template.groupId ?? null),
    configuration: template.configuration,
    isSubLayer: template.isSubLayer ?? false,
    enabled: state?.enabled ?? true,
    integrationId: template.integrationId ?? null,
    archivedAt: state?.archivedAt ?? null,
    origin: 'default',
    userId: 'template',
    createdAt: TEMPLATE_PLACEHOLDER_TIMESTAMP,
    updatedAt: TEMPLATE_PLACEHOLDER_TIMESTAMP,
  } as unknown as Layer
}

export function projectTemplateGroup(
  template: any,
  state: DefaultUserStateRow | null,
  visibilityOverride: boolean | undefined,
): LayerGroup {
  return {
    id: template.templateId,
    name: template.name,
    showInLayerSelector:
      state?.showInLayerSelector ?? template.showInLayerSelector,
    visible: visibilityOverride ?? state?.visible ?? template.visible,
    fadeBasemap: template.fadeBasemap ?? false,
    basemapGroup: template.basemapGroup ?? undefined,
    icon: template.icon ?? undefined,
    order: state?.order ?? template.order,
    parentGroupId:
      state?.parentGroupId !== undefined && state?.parentGroupId !== null
        ? state.parentGroupId
        : (template.parentGroupId ?? null),
    integrationId: template.integrationId ?? null,
    archivedAt: state?.archivedAt ?? null,
    origin: 'default',
    userId: 'template',
    createdAt: TEMPLATE_PLACEHOLDER_TIMESTAMP,
    updatedAt: TEMPLATE_PLACEHOLDER_TIMESTAMP,
  } as unknown as LayerGroup
}
