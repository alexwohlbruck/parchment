import type { ResselMap, ResselStyleChange } from '@/types/ressel.types'

type Spec = Record<string, any> & { id: string }
type Painter = Required<Pick<ResselMap, 'addStyleLayers' | 'changeStyleLayers' | 'removeStyleLayers' | 'setStyleData'>>

/** What the engine calls these layers together. */
export const STYLE_LAYERS = 'parchment'

export const drawsStyleLayers = (engine: ResselMap): engine is ResselMap & Painter =>
  !!(engine.addStyleLayers && engine.changeStyleLayers && engine.removeStyleLayers && engine.setStyleData)

/**
 * People's own layers and canvases, which Ressel reads as MapLibre would. What
 * is asked for in one go reaches the engine as one change, and a hidden layer
 * is kept back so it fetches nothing.
 */
export class ResselStyleLayers {
  private sources = new Map<string, { spec: Record<string, any>; setData: (data: unknown) => void }>()
  /** Bottom to top. */
  private layers: { spec: Spec; visible: boolean }[] = []
  private drawn = new Map<string, Spec>()
  private drawnSources = new Map<string, Record<string, any>>()
  private work: Promise<void> = Promise.resolve()
  private due = false
  private removed = false

  constructor(private readonly engine: Painter) {}

  getSource(id: string) {
    return this.sources.get(id)
  }

  addSource(id: string, spec: Record<string, any>) {
    const { generateId: _, ...rest } = spec
    const source = {
      spec: rest,
      setData: (data: unknown) => {
        source.spec.data = data
        if (this.drawnSources.get(id) !== source.spec) return
        this.queue(() => this.drawnSources.get(id) === source.spec && this.engine.setStyleData(STYLE_LAYERS, id, data as object | string))
      },
    }
    this.sources.set(id, source)
    this.changed()
  }

  removeSource(id: string) {
    this.sources.delete(id)
  }

  getLayer(id: string) {
    return this.layers.find(({ spec }) => spec.id === id)?.spec
  }

  addLayer(spec: Spec, visible: boolean) {
    this.layers = [...this.layers.filter(layer => layer.spec.id !== spec.id), { spec, visible }]
    this.changed()
  }

  removeLayer(id: string) {
    this.layers = this.layers.filter(({ spec }) => spec.id !== id)
    this.changed()
  }

  show(id: string, visible: boolean) {
    const layer = this.layers.find(({ spec }) => spec.id === id)
    if (!layer || layer.visible === visible) return
    layer.visible = visible
    this.changed()
  }

  setPaint(id: string, property: string, value: unknown) {
    const layer = this.layers.find(({ spec }) => spec.id === id)
    if (!layer) return
    layer.spec = { ...layer.spec, paint: { ...layer.spec.paint, [property]: value } }
    this.changed()
  }

  /** Resolves once everything asked for so far has been handed over. */
  settled() {
    return this.work
  }

  remove() {
    this.removed = true
  }

  private changed() {
    if (this.due) return
    this.due = true
    this.queue(() => {
      this.due = false
      return this.apply()
    })
  }

  private queue(task: () => unknown) {
    this.work = this.work.then(async () => {
      if (this.removed) return
      await task()
    }).catch(error => console.warn('[ressel] own layers not drawn', error))
  }

  private async apply() {
    const wanted = this.layers.filter(({ spec, visible }) => visible && this.sources.has(spec.source)).map(({ spec }) => spec)
    const stale = (spec: Spec) => this.drawnSources.get(spec.source) !== this.sources.get(spec.source)!.spec
    let kept = wanted.filter(spec => this.drawn.get(spec.id) === spec && !stale(spec))
    // A layer that changed place has to come off and go back on.
    const order = [...this.drawn.keys()].filter(id => kept.some(spec => spec.id === id))
    const firstMoved = kept.findIndex((spec, i) => spec.id !== order[i])
    if (firstMoved >= 0) kept = kept.slice(0, firstMoved)

    const gone = [...this.drawn.keys()].filter(id => !kept.some(spec => spec.id === id))
    if (gone.length) {
      if (kept.length) await this.engine.changeStyleLayers(STYLE_LAYERS, { layers: Object.fromEntries(gone.map(id => [id, null])) })
      else {
        this.engine.removeStyleLayers(STYLE_LAYERS)
        this.drawnSources.clear()
      }
      for (const id of gone) this.drawn.delete(id)
    }

    const add = wanted.filter(spec => !kept.includes(spec))
    if (!add.length) return
    try {
      await this.put(add, wanted, kept)
    } catch {
      // A change is made whole or not at all, so one bad layer must not cost the others.
      for (const spec of add) {
        await this.put([spec], wanted, kept).catch(error => console.warn(`[ressel] layer ${spec.id} not drawn`, error))
      }
    }
    this.drawn = new Map(wanted.filter(({ id }) => this.drawn.has(id)).map(spec => [spec.id, this.drawn.get(spec.id)!]))
  }

  private async put(add: Spec[], wanted: Spec[], kept: Spec[]) {
    const sources: Record<string, Record<string, any>> = {}
    for (const { source } of add) {
      const { spec } = this.sources.get(source) ?? {}
      if (spec && this.drawnSources.get(source) !== spec) sources[source] = spec
    }
    const layers = add.map(spec => {
      const above = wanted.slice(wanted.indexOf(spec) + 1).find(other => kept.includes(other))
      return above ? { ...spec, before: above.id } : spec
    })
    const change: ResselStyleChange = { sources, add: layers }
    // Counted as drawn from here, so data that comes meanwhile follows it.
    for (const [id, spec] of Object.entries(sources)) this.drawnSources.set(id, spec)
    try {
      const notes = this.drawn.size
        ? await this.engine.changeStyleLayers(STYLE_LAYERS, change)
        : await this.engine.addStyleLayers(STYLE_LAYERS, { sources, layers }, { slot: 'road' })
      if (notes.length) console.warn('[ressel] own layers', notes)
    } catch (error) {
      for (const id of Object.keys(sources)) this.drawnSources.delete(id)
      throw error
    }
    for (const spec of add) this.drawn.set(spec.id, spec)
  }
}
