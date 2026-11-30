/** The colours a map style sets, by group, in the order an editor lists them. */
export const MAP_STYLE_COLOR_GROUPS = {
  land: [
    'ground',
    'urban',
    'commercial',
    'industrial',
    'grass',
    'wood',
    'water',
    'shallows',
    'sand',
    'pitch',
    'pitchEdge',
    'cemetery',
    'school',
    'hospital',
    'airport',
    'pier',
  ],
  roads: ['highway', 'highwayCasing', 'major', 'majorCasing', 'minor', 'minorCasing', 'path', 'pathCasing', 'rail'],
  buildings: ['roof', 'edge', 'flat'],
  labels: ['strong', 'muted', 'road', 'halo', 'water', 'waterHalo'],
  street: ['asphalt', 'kerb', 'sky'],
} as const

export type MapStyleColorGroup = keyof typeof MAP_STYLE_COLOR_GROUPS

/** One flavor of a style, every colour a six-digit hex. */
export type MapStyleColors = {
  [G in MapStyleColorGroup]: Record<(typeof MAP_STYLE_COLOR_GROUPS)[G][number], string>
}

export const MAP_STYLE_FONTS = ['Geist', 'Inter', 'Roboto', 'EB Garamond'] as const
export type MapStyleFont = (typeof MAP_STYLE_FONTS)[number]

export interface MapStylePalette {
  light: MapStyleColors
  dark: MapStyleColors
  font: MapStyleFont
  uppercaseRoadLabels: boolean
}

export interface CustomMapStyle {
  id: string
  name: string
  palette: MapStylePalette
  createdAt: string
  updatedAt: string
}
