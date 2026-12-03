import type { Language } from '../i18n/languages'
import {
  getPlaceType as getOSMPlaceType,
  type GeometryType,
} from '../osm/osm-presets'

export function getPlaceType(
  tags: Record<string, string>,
  language: Language = 'en-US',
  geometry: GeometryType = 'point',
): string {
  return getOSMPlaceType(tags, language, geometry)
}
