import { cssHslToHex } from '@/lib/color/theme-color'
import { useStorage } from '@vueuse/core'
import { DEFAULT_SERVER_URL } from '@/lib/app-info'

// Dynamic color functions for reactive theme updates
export function getPlacePolygonFillColor(): string {
  return cssHslToHex('hsl(var(--primary))')
}

export function getPlacePolygonStrokeColor(): string {
  return cssHslToHex('hsl(var(--primary))')
}

// Reactive server URL
export const serverUrl = useStorage(
  'parchment-selected-server',
  DEFAULT_SERVER_URL,
)
