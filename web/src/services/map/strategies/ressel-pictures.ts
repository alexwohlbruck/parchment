import { createExpression } from '@maplibre/maplibre-gl-style-spec'
import type { ResselMap, ResselPicture } from '@/types/ressel.types'

type Pair = [lng: number, lat: number]

/** MapLibre's image source: `coordinates` clockwise from the top left. */
export interface PictureSource {
  type: 'image'
  url: string
  coordinates: [Pair, Pair, Pair, Pair]
}

export interface PictureLayer {
  id: string
  source: string
  layout?: Record<string, unknown>
  paint?: Record<string, unknown>
}

const OPACITY = {
  type: 'number',
  'property-type': 'data-constant',
  expression: { interpolated: true, parameters: ['zoom'] },
} as any

function opacityAt(value: unknown, zoom: number): number {
  if (!Array.isArray(value)) return typeof value === 'number' ? value : 1
  const parsed = createExpression(value, OPACITY)
  return parsed.result === 'success' ? Math.round(parsed.value.evaluate({ zoom }) * 100) / 100 : 1
}

/**
 * MapLibre's image sources and the raster layers over them, as pictures Ressel
 * lays on the ground. It takes a plain number for the opacity, so one that goes
 * by zoom is followed here; a picture nobody can see is taken off the map.
 */
export class ResselPictures {
  private sources = new Map<string, PictureSource>()
  private layers = new Map<string, PictureLayer>()
  private drawn = new Map<string, { picture: ResselPicture; opacity: number; source: PictureSource }>()

  constructor(
    private readonly addImage: NonNullable<ResselMap['addImage']>,
    private readonly zoom: () => number,
  ) {}

  getSource(id: string) {
    if (!this.sources.has(id)) return undefined
    return {
      updateImage: (change: Partial<PictureSource>) => {
        this.sources.set(id, { ...this.sources.get(id)!, ...change })
        this.follow()
      },
    }
  }

  addSource(id: string, source: PictureSource) {
    this.sources.set(id, source)
  }

  removeSource(id: string) {
    this.sources.delete(id)
  }

  getLayer(id: string) {
    return this.layers.get(id)
  }

  addLayer(layer: PictureLayer) {
    this.layers.set(layer.id, layer)
    this.follow()
  }

  removeLayer(id: string) {
    this.layers.delete(id)
    this.takeOff(id)
  }

  setLayoutProperty(id: string, property: string, value: unknown) {
    this.change(id, 'layout', property, value)
  }

  setPaintProperty(id: string, property: string, value: unknown) {
    this.change(id, 'paint', property, value)
  }

  private change(id: string, kind: 'layout' | 'paint', property: string, value: unknown) {
    const layer = this.layers.get(id)
    if (!layer) return
    this.layers.set(id, { ...layer, [kind]: { ...layer[kind], [property]: value } })
    this.follow()
  }

  private takeOff(id: string) {
    this.drawn.get(id)?.picture.remove()
    this.drawn.delete(id)
  }

  /** Brings the map in line with the layers and the zoom. */
  follow() {
    for (const [id, layer] of this.layers) {
      const source = this.sources.get(layer.source)
      const opacity = layer.layout?.visibility === 'none' ? 0 : opacityAt(layer.paint?.['raster-opacity'], this.zoom())
      if (!source || opacity <= 0) {
        this.takeOff(id)
        continue
      }
      const failed = (error: unknown) => console.warn(`[ressel] picture ${id} not drawn`, error)
      const shown = this.drawn.get(id)
      const area = source.coordinates.map(([lon, lat]) => ({ lon, lat }))
      if (!shown) {
        try {
          const picture = this.addImage(id, { image: source.url, area, slot: 'road', tone: { opacity } })
          picture.ready.catch(failed)
          this.drawn.set(id, { picture, opacity, source })
        } catch (error) {
          failed(error)
        }
        continue
      }
      if (shown.opacity === opacity && shown.source === source) continue
      this.drawn.set(id, { ...shown, opacity, source })
      shown.picture.set({
        tone: { opacity },
        ...(shown.source !== source && { image: source.url, area }),
      }).catch(failed)
    }
  }
}
