import type { ResselMap, ResselOverlay } from '@/types/ressel.types'
import { overlayData, overlayLook, type StyleLayer } from '@/lib/map/ressel/overlay-look'

interface DrawnLayer {
  spec: StyleLayer
  overlay: ResselOverlay
  order: number
}

/** The slice of MapLibre's sources and layers that `useMapOverlay` calls, drawn with Ressel's overlays. */
export class ResselLayers {
  private sources = new Map<string, { data: unknown; setData: (data: unknown) => void }>()
  /** Bottom to top. */
  private layers: DrawnLayer[] = []

  constructor(private readonly draw: NonNullable<ResselMap['overlay']>) {}

  private find(id: string) {
    return this.layers.find(({ spec }) => spec.id === id)
  }

  getSource(id: string) {
    return this.sources.get(id)
  }

  addSource(id: string, { data }: { data: unknown }) {
    const source = {
      data,
      setData: (next: unknown) => {
        source.data = next
        for (const { spec, overlay } of this.layers) {
          if (spec.source === id) overlay.set(overlayData(spec, next))
        }
      },
    }
    this.sources.set(id, source)
  }

  removeSource(id: string) {
    this.sources.delete(id)
  }

  getLayer(id: string) {
    return this.find(id)?.spec
  }

  /** What was given with a feature that was hit. */
  properties(id: string, key: string) {
    return this.find(id)?.overlay.get(key)?.properties
  }

  addLayer(spec: StyleLayer) {
    const order = (this.layers.at(-1)?.order ?? -1) + 1
    const look = overlayLook(spec, order)
    if (!look) return
    let overlay: ResselOverlay
    try {
      overlay = this.draw(spec.id, look)
    } catch (error) {
      console.warn(`[ressel] layer ${spec.id} not drawn`, error)
      return
    }
    const visibility = (spec.layout as { visibility?: string } | undefined)?.visibility
    if (visibility === 'none') overlay.show(false)
    overlay.set(overlayData(spec, this.sources.get(spec.source)?.data))
    this.layers.push({ spec, overlay, order })
  }

  removeLayer(id: string) {
    this.find(id)?.overlay.remove()
    this.layers = this.layers.filter(({ spec }) => spec.id !== id)
  }

  setPaintProperty(id: string, property: string, value: unknown) {
    const layer = this.find(id)
    if (!layer) return
    layer.spec = { ...layer.spec, paint: { ...layer.spec.paint, [property]: value } }
    layer.overlay.setLook(overlayLook(layer.spec, layer.order)!)
  }

  setLayoutProperty(id: string, property: string, value: unknown) {
    const layer = this.find(id)
    if (!layer) return
    layer.spec = { ...layer.spec, layout: { ...layer.spec.layout, [property]: value } }
    if (property === 'visibility') layer.overlay.show(value !== 'none')
    else layer.overlay.setLook(overlayLook(layer.spec, layer.order)!)
  }

  moveLayer(id: string, before?: string) {
    const layer = this.find(id)
    if (!layer) return
    const rest = this.layers.filter(other => other !== layer)
    const at = before ? rest.findIndex(({ spec }) => spec.id === before) : -1
    rest.splice(at < 0 ? rest.length : at, 0, layer)
    if (rest.every((other, i) => other === this.layers[i])) return
    this.layers = rest
    rest.forEach((other, order) => {
      other.order = order
      other.overlay.setLook(overlayLook(other.spec, order)!)
    })
  }
}
