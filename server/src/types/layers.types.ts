/** Wire values for `layers.type`; several client features branch on them. */
export const LayerType = {
  CUSTOM: 'custom',
  STREET_VIEW: 'street-view',
  TRANSIT: 'transit',
  FRIENDS: 'friends',
  TRACKERS: 'trackers',
  NOTES: 'notes',
  /** A raster source the satellite basemap can draw; never an overlay. */
  IMAGERY: 'imagery',
} as const

export const MapEngine = {
  MAPBOX: 'mapbox',
  MAPLIBRE: 'maplibre',
  IMMERSIVE: 'immersive',
  RESSEL: 'ressel',
} as const

export type LayerType = (typeof LayerType)[keyof typeof LayerType]
export type MapEngine = (typeof MapEngine)[keyof typeof MapEngine]

export const LAYER_TYPES = Object.values(LayerType) as [LayerType, ...LayerType[]]
export const MAP_ENGINES = Object.values(MapEngine) as [MapEngine, ...MapEngine[]]

/** The style-spec layer a layer draws. Stored whole; the server never reads into it. */
export type LayerConfiguration = Record<string, unknown>

export interface CreateLayerParams {
  name: string
  type?: LayerType
  engine?: MapEngine[]
  showInLayerSelector?: boolean
  visible?: boolean
  fadeBasemap?: boolean
  icon?: string | null
  order: number
  groupId?: string | null
  configuration: LayerConfiguration
  isSubLayer?: boolean
  enabled?: boolean
  integrationId?: string | null
  userId: string
}

export interface CreateLayerGroupParams {
  name: string
  showInLayerSelector?: boolean
  visible?: boolean
  fadeBasemap?: boolean
  icon?: string | null
  order: number
  parentGroupId?: string | null
  integrationId?: string | null
  userId: string
}

export interface ReorderParams {
  items: {
    id: string
    order: number
    groupId?: string | null
  }[]
}

/**
 * Fields shared by every default template. Templates are read-only: a user
 * can add one to their library, remove it, reorder it and toggle it, but the
 * definition itself only ever changes here.
 */
interface DefaultTemplateBase {
  /** One-liner shown in the layer store. Only needed on store-item roots. */
  description?: string
  /**
   * Whether a fresh library includes this template. Defaults to true; set it
   * false for bundles that live in the store until the user adds them.
   * Only meaningful on a store-item root (a top-level group or an ungrouped
   * layer) — members follow whatever their group does.
   */
  installedByDefault?: boolean
}

// Default layer template (for the server-side registry).
// `type` MUST be one of the `LayerType` enum values — several client features
// (street view control, transit basemap fade, etc.) branch on it.
export interface DefaultLayerTemplate extends DefaultTemplateBase {
  templateId: string
  name: string
  type: LayerType
  engine?: MapEngine[]
  showInLayerSelector: boolean
  visible: boolean
  fadeBasemap?: boolean
  icon?: string | null
  order: number
  groupId: string | null
  configuration: any
  isSubLayer: boolean
  integrationId?: string | null
}

export interface DefaultLayerGroupTemplate extends DefaultTemplateBase {
  templateId: string
  name: string
  showInLayerSelector: boolean
  visible: boolean
  fadeBasemap?: boolean
  /**
   * A group of the basemap's own layers this group switches on with itself,
   * named as a key of the client's `layerGroups` (`web/src/lib/map-style`).
   *
   * For cartography the basemap is the only place that can draw correctly —
   * the cycling tint has to be exactly as wide as the road under it at every
   * zoom, which only the layer that draws that road can promise. Template-only
   * and never user-editable, so unlike `fadeBasemap` it needs no column.
   */
  basemapGroup?: string
  icon?: string | null
  order: number
  parentGroupId?: string | null
  integrationId?: string | null
}
