import { t } from 'elysia'
import type { TObject, TString } from '@sinclair/typebox'
import {
  MAP_STYLE_COLOR_GROUPS,
  MAP_STYLE_FONTS,
  type MapStyleColorGroup,
  type MapStyleColors,
} from './map-style.types'

/** What each colour paints, for the API docs and for a model designing a palette. */
const DESCRIPTIONS: { [G in MapStyleColorGroup]: Record<keyof MapStyleColors[G], string> } = {
  land: {
    ground: 'Bare land, the colour most of the map is',
    urban: 'Residential neighbourhoods',
    commercial: 'Shops and offices',
    industrial: 'Industry and railyards',
    grass: 'Parks and lawns',
    wood: 'Forest',
    water: 'Seas, lakes and rivers',
    shallows: 'Intermittent water and shallows',
    sand: 'Beaches and sand',
    pitch: 'Sports pitches',
    pitchEdge: "A pitch's outline",
    cemetery: 'Cemeteries',
    school: 'School and university grounds',
    hospital: 'Hospital grounds',
    airport: 'Airport grounds',
    pier: 'Piers and bridge decks',
  },
  roads: {
    highway: 'Motorways',
    highwayCasing: "A motorway's edge",
    major: 'Main roads',
    majorCasing: "A main road's edge",
    minor: 'Side streets',
    minorCasing: "A side street's edge",
    path: 'Footpaths and cycleways',
    pathCasing: "A path's edge",
    rail: 'Railways',
  },
  buildings: {
    roof: '3D building roofs and walls',
    edge: 'Building outlines',
    flat: 'Buildings drawn flat',
  },
  labels: {
    strong: 'Place names and important labels',
    muted: 'Secondary labels',
    road: 'Street names',
    halo: 'The outline behind labels; usually close to the ground colour',
    water: 'Names of seas, lakes and rivers',
    waterHalo: 'The outline behind water names; usually close to the water colour',
  },
  street: {
    asphalt: 'Road surface at street zoom',
    kerb: 'Kerb at street zoom',
    sky: 'The sky above the horizon when the map is tilted',
  },
}

const color = (description: string) => t.String({ pattern: '^#[0-9a-fA-F]{6}$', description })

const group = <G extends MapStyleColorGroup>(name: G) =>
  t.Object(
    Object.fromEntries(MAP_STYLE_COLOR_GROUPS[name].map(key => [key, color((DESCRIPTIONS[name] as Record<string, string>)[key])])),
  ) as unknown as TObject<Record<keyof MapStyleColors[G], TString>>

export const MapStyleColorsSchema = t.Object({
  land: group('land'),
  roads: group('roads'),
  buildings: group('buildings'),
  labels: group('labels'),
  street: group('street'),
})

export const MapStylePaletteSchema = t.Object({
  light: MapStyleColorsSchema,
  dark: MapStyleColorsSchema,
  font: t.UnionEnum(MAP_STYLE_FONTS, { description: 'Typeface for every label' }),
  uppercaseRoadLabels: t.Boolean({ description: 'Set street names in capitals' }),
})

