import { api } from '@/lib/api'
import { legiblePalette } from '@/lib/map-style/style-palette'
import { useMapStylesStore } from '@/stores/map-style/map-styles.store'
import type { CustomMapStyle, MapStylePalette } from '@/types/map-style.types'

export function useMapStyleService() {
  const store = useMapStylesStore()

  async function fetchStyles() {
    const { data } = await api.get<{ styles: CustomMapStyle[] }>('/map-styles')
    store.setStyles(data.styles)
  }

  async function createStyle(input: { name: string; palette: MapStylePalette }) {
    const { data } = await api.post<{ style: CustomMapStyle }>('/map-styles', input)
    store.upsert(data.style)
    return data.style
  }

  async function updateStyle(id: string, input: { name?: string; palette?: MapStylePalette }) {
    const { data } = await api.patch<{ style: CustomMapStyle }>(`/map-styles/${id}`, input)
    store.upsert(data.style)
    return data.style
  }

  async function deleteStyle(id: string) {
    await api.delete(`/map-styles/${id}`)
    store.remove(id)
  }

  /** A style for the described look, with any label the model left unreadable fixed. */
  async function designStyle(description: string) {
    const { data } = await api.post<{ name: string; palette: MapStylePalette }>('/map-styles/generate', { description })
    return { name: data.name, palette: legiblePalette(data.palette) }
  }

  return { fetchStyles, createStyle, updateStyle, deleteStyle, designStyle }
}
