// Import the types from the server
import type {
  OsmElementType,
  OsmLiveElement,
  SubmitEditInput,
  SubmitEditResult,
} from '@server/types/osm-edit.types'
import type { FieldDefinition, GeometryType } from '@server/lib/osm/osm-presets'
import type { OsmEdit as OsmEditRow } from '@server/schema/osm-edits.schema'
import type { Serialized } from '@server/types/wire.types'
import type { NsiBrand } from '@server/lib/osm/nsi'
import type { TagSuggestion } from '@server/lib/osm/taginfo'
import type { IconPack } from '@/types/icon.types'

export type {
  NsiBrand,
  TagSuggestion,
  OsmElementType,
  OsmLiveElement,
  SubmitEditInput,
  SubmitEditResult,
  FieldDefinition,
  GeometryType,
}

export type OsmEdit = Serialized<OsmEditRow>

/** A preset in the picker, carrying the app's resolved POI icon. */
export interface PresetSummary {
  id: string
  name: string
  iconName: string
  iconPack: IconPack
  iconCategory: string
  geometry: GeometryType[]
  tags: Record<string, string>
  addTags?: Record<string, string>
}

/** A preset with its editable field definitions, as served by GET /osm/presets/:id. */
export interface EditablePreset extends PresetSummary {
  fields: FieldDefinition[]
}

/** A chain offered in the place-type search, with the type it belongs to. */
export interface BrandChoice {
  brand: NsiBrand
  preset: PresetSummary
}

export interface TagChange {
  key: string
  from: string | null
  to: string | null
}

/** Suggested updates to a feature's tags, and the chain they come from. */
export interface TagUpgrade {
  changes: TagChange[]
  brand: NsiBrand | null
}

export interface DuplicateCandidate {
  osm: string
  name: string | null
  placeType: string | null
  lat: number
  lng: number
  distanceM: number
}
