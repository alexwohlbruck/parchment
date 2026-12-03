import { describe, it, expect } from 'vitest'
import {
  addAnnotation,
  addGroup,
  addLayer,
  fileInDestination,
  patchAnnotation,
  patchGroup,
  patchLayer,
  removeAnnotation,
  removeLayer,
  setMapSettings,
} from './canvas-body'
import { canvasStack, parentGroupId } from './canvas-stack'
import type {
  CanvasAnnotation,
  CanvasBody,
  CanvasGroup,
  CanvasLayer,
} from '@/types/canvas.types'

const pin = (id: string): CanvasAnnotation =>
  ({ id, tool: 'pin', positions: [[0, 0]] }) as CanvasAnnotation
const layer = (id: string): CanvasLayer =>
  ({
    id,
    kind: 'style',
    name: id,
    visible: true,
    configuration: {},
  }) as CanvasLayer
const group = (id: string, over: Partial<CanvasGroup> = {}): CanvasGroup => ({
  id,
  name: id,
  visible: true,
  children: [],
  ...over,
})

function body(): CanvasBody {
  let next: CanvasBody = { layers: [], annotations: [] }
  next = addGroup(next, group('g', { collapsed: true }), null)
  next = addLayer(next, layer('l1'), null)
  next = addAnnotation(next, pin('a1'), null)
  return next
}

describe('canvas body edits', () => {
  it('leaves the body it was given untouched', () => {
    const before = body()
    const snapshot = JSON.stringify(before)
    patchAnnotation(before, 'a1', { label: 'x' })
    removeLayer(before, 'l1')
    addLayer(before, layer('l2'), 'g')
    expect(JSON.stringify(before)).toBe(snapshot)
  })

  it('patches only the annotation, layer or group that was named', () => {
    const start = addAnnotation(body(), pin('a2'), null)
    const next = patchAnnotation(start, 'a2', { label: 'here' })
    expect(next.annotations?.find(a => a.id === 'a2')?.label).toBe('here')
    expect(next.annotations?.find(a => a.id === 'a1')).toBe(
      start.annotations?.find(a => a.id === 'a1'),
    )
    expect(patchLayer(start, 'l1', { visible: false }).layers[0].visible).toBe(
      false,
    )
    expect(patchGroup(start, 'g', { name: 'renamed' }).groups?.[0].name).toBe(
      'renamed',
    )
  })

  it('removes a mark or a layer from the document and from the stack', () => {
    const withoutMark = removeAnnotation(body(), 'a1')
    expect(withoutMark.annotations).toEqual([])
    expect(canvasStack(withoutMark).map(e => e.id)).not.toContain('a1')

    const withoutLayer = removeLayer(body(), 'l1')
    expect(withoutLayer.layers).toEqual([])
    expect(canvasStack(withoutLayer).map(e => e.id)).not.toContain('l1')
  })

  it('files new work at the top level when there is no destination', () => {
    const next = addLayer(body(), layer('l2'), null)
    expect(parentGroupId(next, 'l2')).toBeNull()
    expect(next.groups?.[0].collapsed).toBe(true)
  })

  it('files new work in the destination group and opens it', () => {
    const next = addAnnotation(body(), pin('a2'), 'g')
    expect(parentGroupId(next, 'a2')).toBe('g')
    expect(next.groups?.find(g => g.id === 'g')?.collapsed).toBe(false)
  })

  it('nests a new group inside the destination', () => {
    const next = addGroup(body(), group('inner'), 'g')
    expect(parentGroupId(next, 'inner')).toBe('g')
  })

  it('files an id that is already in the document', () => {
    const start = { ...body(), layers: [...body().layers, layer('l2')] }
    expect(parentGroupId(fileInDestination(start, 'l2', 'g'), 'l2')).toBe('g')
  })

  it('sets and clears the map settings', () => {
    const settings = { basemap: 'x' } as never
    expect(setMapSettings(body(), settings).mapSettings).toBe(settings)
    expect(setMapSettings(body(), undefined).mapSettings).toBeUndefined()
  })
})
