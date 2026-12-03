import { cssHslToHex } from '@/lib/utils'
import { useStorage } from '@vueuse/core'
import { DEFAULT_SERVER_URL } from '@/lib/constants'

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
