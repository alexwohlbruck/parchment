export const ACCENT_COLORS = [
  'parchment',
  'ink',
  'compass',
  'coral',
  'amber',
  'peach',
  'citrine',
  'olive',
  'forest',
  'moss',
  'teal',
  'sky',
  'cobalt',
  'periwinkle',
  'indigo',
  'violet',
  'iris',
  'magenta',
] as const

export type AccentColor = (typeof ACCENT_COLORS)[number]

export const DEFAULT_ACCENT_COLOR: AccentColor = 'parchment'
