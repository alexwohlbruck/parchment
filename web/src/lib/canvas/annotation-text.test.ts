import { describe, it, expect } from 'vitest'
import {
  annotationPlateSpecs,
  annotationTextPaint,
  textPlateId,
} from './annotation-text'
import { annotationFeature } from './annotation-features'
import { createAnnotation } from './annotation-tools'
import { runLayers } from './render/annotation-layers'
import { annotation } from '@/test/fixtures/canvas/annotation-fixtures'

const text = (over = {}) =>
  annotation({ tool: 'text', positions: [[1, 2]], label: 'Hello', color: '#2563eb', ...over })

describe('text marks', () => {
  it('draw as a labelled point, whatever the label toggle says', () => {
    const feature = annotationFeature(text({ labelVisible: false }))
    expect(feature?.geometry).toEqual({ type: 'Point', coordinates: [1, 2] })
    expect(feature?.properties?.label).toBe('Hello')
  })

  it('wear a halo by default and a plate when asked', () => {
    expect(annotationTextPaint(text())).toMatchObject({ plate: null })
    expect(annotationTextPaint(text()).haloWidth).toBeGreaterThan(0)
    expect(annotationTextPaint(text({ textBackground: 'none' })).haloWidth).toBe(0)
    expect(annotationTextPaint(text({ textBackground: 'plate' })).plate).not.toBeNull()
  })

  it('always put a note on a light card', () => {
    const day = annotationTextPaint(text({ tool: 'note' }), c => c, false)
    const night = annotationTextPaint(text({ tool: 'note' }), c => c, true)
    expect(day.plate).toEqual(night.plate)
    expect(day.plate).not.toBeNull()
  })

  it('ask for each plate once, and none for bare text', () => {
    const specs = annotationPlateSpecs(
      [text({ tool: 'note' }), text({ id: 'b', tool: 'note' }), text({ id: 'c' })],
      c => c,
      false,
    )
    expect(specs).toHaveLength(1)
    expect(textPlateId(specs[0])).not.toContain('#')
  })

  it('only ask the style for the text layers in use', () => {
    expect(runLayers([text()])).toMatchObject({ texts: true, plates: false, notes: false, labels: false })
    expect(runLayers([text({ tool: 'note' })])).toMatchObject({ notes: true, texts: false })
    expect(runLayers([text({ label: '' })])).toMatchObject({ texts: false, strokes: [] })
  })

  it('start a note in sticky-note yellow', () => {
    expect(createAnnotation('note', [[0, 0]]).color).toBe('citrine')
  })
})
