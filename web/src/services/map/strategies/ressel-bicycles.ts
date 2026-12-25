import type { ResselBicyclePart, ResselBicycles } from '@/types/ressel.types'
import type { Layer } from '@/types/map.types'

const PARTS: Record<string, ResselBicyclePart> = {
  'default:group:cycling:cycleways': 'cycleways',
  'default:group:cycling:bicycle-paths': 'paths',
  'default:group:cycling:proposed-bikeways': 'planned',
  'default:group:cycling:bike-routes': 'routes',
}

/** The part of the engine's bicycle layer that stands for a layer of the library, if one does. */
export const bicyclePart = ({ groupId, origin }: Pick<Layer, 'groupId' | 'origin'>): ResselBicyclePart | undefined =>
  origin === 'default' && groupId ? PARTS[groupId] : undefined

/**
 * The library's bicycle network as the engine draws it, on its own streets. A
 * part shows while any layer it stands for does.
 */
export class ResselBicycleLayers {
  private layers = new Map<string, { part: ResselBicyclePart; visible: boolean }>()
  private streets = false
  private due = false

  constructor(private readonly engine: ResselBicycles) {}

  has(id: string) {
    return this.layers.has(id)
  }

  add(id: string, part: ResselBicyclePart, visible: boolean) {
    this.layers.set(id, { part, visible })
    this.changed()
  }

  remove(id: string) {
    if (this.layers.delete(id)) this.changed()
  }

  show(id: string, visible: boolean) {
    const layer = this.layers.get(id)
    if (!layer || layer.visible === visible) return
    layer.visible = visible
    this.changed()
  }

  /** The tint of streets with room for bicycles. */
  showStreets(visible: boolean) {
    this.streets = visible
    this.changed()
  }

  /** A group switches layer by layer, which reaches the engine as one change. */
  private changed() {
    if (this.due) return
    this.due = true
    queueMicrotask(() => {
      this.due = false
      const shown = [...this.layers.values()].filter(({ visible }) => visible).map(({ part }) => part)
      const parts = [...new Set<ResselBicyclePart>([...(this.streets ? ['streets' as const] : []), ...shown])]
      if (parts.length) this.engine.show({ parts })
      else this.engine.hide()
    })
  }
}
