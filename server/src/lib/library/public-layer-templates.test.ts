import { describe, expect, test } from 'bun:test'
import { publicLayerTemplates } from './public-layer-templates'
import {
  DEFAULT_GROUP_TEMPLATES,
  DEFAULT_LAYER_TEMPLATES,
} from '../../constants/default-layers'
import { DEFAULT_IMAGERY_STACK } from '../../constants/default-imagery'

const templates = publicLayerTemplates({
  layers: DEFAULT_LAYER_TEMPLATES,
  groups: DEFAULT_GROUP_TEMPLATES,
})

describe('publicLayerTemplates', () => {
  test('keeps only imagery sources', () => {
    expect(templates.layers.length).toBeGreaterThan(0)
    expect(templates.layers.every((layer) => layer.type === 'imagery')).toBe(true)
  })

  test('keeps the keyless sources', () => {
    const ids = templates.layers.map((layer) => layer.templateId)
    expect(ids).toEqual(
      expect.arrayContaining([
        'default:imagery-usgs-naip',
        'default:imagery-usgs',
        'default:imagery-s2cloudless',
      ]),
    )
  })

  test('keeps every source in the default stack', () => {
    const ids = new Set(templates.layers.map((layer) => layer.templateId))
    for (const id of DEFAULT_IMAGERY_STACK) expect(ids.has(id)).toBe(true)
  })

  test('keeps only the groups those sources sit in', () => {
    expect(templates.groups.map((group) => group.templateId)).toEqual([
      'default:group:imagery',
    ])
  })
})
