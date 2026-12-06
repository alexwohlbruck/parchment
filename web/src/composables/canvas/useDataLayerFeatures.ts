/**
 * A data layer's features, for the style pickers. Inline data is read as is;
 * a layer pointed at a URL is fetched once per URL and remembered, since the
 * map already has it and the dialog may open many times.
 */
import { shallowRef, watch, type Ref } from 'vue'
import type { Feature } from 'geojson'
import type { CanvasDataLayer } from '@/types/canvas.types'

const remote = new Map<string, Promise<Feature[]>>()

function fetchFeatures(url: string): Promise<Feature[]> {
  let pending = remote.get(url)
  if (!pending) {
    pending = fetch(url)
      .then(response => (response.ok ? response.json() : null))
      .then(json => (Array.isArray(json?.features) ? json.features : []))
      .catch(() => [])
    remote.set(url, pending)
  }
  return pending
}

export function useDataLayerFeatures(layer: Ref<CanvasDataLayer | null>) {
  const features = shallowRef<Feature[]>([])
  const loading = shallowRef(false)

  watch(
    () => [layer.value?.url, layer.value?.data] as const,
    async ([url, data]) => {
      if (!url) {
        features.value = data?.features ?? []
        return
      }
      loading.value = true
      const fetched = await fetchFeatures(url)
      if (layer.value?.url === url) features.value = fetched
      loading.value = false
    },
    { immediate: true },
  )

  return { features, loading }
}
