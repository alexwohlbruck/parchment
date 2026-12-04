import { describe, test, expect } from 'vitest'
import { treeFamily, treeInstance, walkLine, TREE_FAMILIES, TREE_OBJECTS, type TreeFamily } from './trees'
import { treeLayers } from '@/lib/map-style/detail-layers'

describe('trees', () => {
  const at = (props: Record<string, unknown>) =>
    treeInstance({ properties: { id: 'node/1', ...props } }, -73.97, 40.76)!

  test('measured tags beat estimates beat girth beats a guess', () => {
    expect(at({ height: '18', est_height: '9' }).height).toBe(18)
    expect(at({ est_height: '9' }).height).toBe(9)
    // Girth in metres times the allometric ratio, when nothing else is given.
    expect(at({ circumference: '1.2' }).height).toBeCloseTo(13.2, 5)
    expect(at({}).height).toBeGreaterThan(0)
  })

  test('a measured crown sets the width directly', () => {
    expect(at({ diameter_crown: '11' }).width).toBe(11)
  })

  test('an unmeasured tree keeps its model\'s proportions, give or take', () => {
    const t = at({})
    expect(t.width).toBeUndefined()
    expect(t.spread / t.height).toBeGreaterThanOrEqual(0.85)
    expect(t.spread / t.height).toBeLessThanOrEqual(1.15)
  })

  test('an absurd height is ignored in favour of a plausible one', () => {
    // OSM heights include typos and units; a 400m tree is neither.
    expect(at({ height: '400' }).height).toBeLessThan(25)
    expect(at({ height: 'tall' }).height).toBeLessThan(25)
  })

  test('an untagged tree is shaped from its id, so it is stable', () => {
    const first = treeInstance({ properties: { id: 'node/12345' } }, -73.97, 40.76)!
    const again = treeInstance({ properties: { id: 'node/12345' } }, -73.97, 40.76)!
    expect(again).toEqual(first)
    // And two trees differ, or a street would be a row of clones.
    const other = treeInstance({ properties: { id: 'node/12346' } }, -73.97, 40.76)!
    expect(other.height).not.toBe(first.height)
    expect(other.heading).not.toBe(first.heading)
  })

  test('family comes from the taxon first, then the leaf type', () => {
    expect(treeFamily({ genus: 'Pinus' })).toBe('pine')
    expect(treeFamily({ genus: 'Washingtonia' })).toBe('fanPalm')
    expect(treeFamily({ species: 'Phoenix dactylifera' })).toBe('datePalm')
    expect(treeFamily({ genus: 'Roystonea' })).toBe('palm')
    expect(treeFamily({ species: 'Prunus serrulata' })).toBe('blossom')
    expect(treeFamily({ genus: 'Sabal' })).toBe('fanPalm')
    expect(treeFamily({ genus: 'Cocos' })).toBe('palm')
    expect(treeFamily({ leaf_type: 'needleleaved' })).toBe('conifer')
    // Most palms carry only a leaf type; the id picks one from the mixed family.
    expect(treeFamily({ leaf_type: 'palm' })).toBe('palm')
    expect(treeFamily({ leaf_type: 'broadleaved' })).toBe('broadleaf')
    // A genus that names a conifer wins over a leaf type that disagrees.
    expect(treeFamily({ genus: 'Picea', leaf_type: 'broadleaved' })).toBe('conifer')
    expect(treeFamily({})).toBe('broadleaf')
  })

  test('a family only ever draws its own models', () => {
    const genus: Record<TreeFamily, string> = {
      broadleaf: '',
      conifer: 'Picea',
      pine: 'Pinus',
      palm: 'Roystonea',
      fanPalm: 'Washingtonia',
      datePalm: 'Phoenix',
      blossom: 'Prunus',
    }
    for (const [family, models] of Object.entries(TREE_FAMILIES) as [TreeFamily, readonly string[]][]) {
      const drawn = new Set(
        Array.from({ length: 60 }, (_, i) =>
          treeInstance(
            { properties: { id: `node/${i}`, genus: genus[family] } },
            -73.97,
            40.76,
          )!.model,
        ),
      )
      for (const model of drawn) expect(models, family).toContain(model)
      // And uses more than one of them, or the variety is theoretical.
      expect(drawn.size, family).toBeGreaterThan(1)
    }
  })

  test('street trees are shorter than the ones with room', () => {
    const height = (props: Record<string, unknown>) =>
      Array.from({ length: 40 }, (_, i) =>
        treeInstance({ properties: { id: `node/${i}`, ...props } }, -73.97, 40.76)!.height,
      ).reduce((a, b) => a + b) / 40
    expect(height({ denotation: 'street' })).toBeLessThan(height({}))
  })

  test('the 3D form starts at the same zoom as the flat one', () => {
    const flat = treeLayers('light').find(l => l['source-layer'] === TREE_OBJECTS.sourceLayer)
    expect(TREE_OBJECTS.minzoom).toBe(flat.minzoom)
  })
})

describe('tree rows', () => {
  /** Roughly a hundred metres due east, at this latitude. */
  const line: Array<[number, number]> = [
    [-73.97, 40.76],
    [-73.9688, 40.76],
  ]

  test('a line is planted at an even spacing', () => {
    const points = walkLine(line, 10)
    // ~101m of line at 10m spacing, plus the start.
    expect(points.length).toBeGreaterThan(8)
    expect(points.length).toBeLessThan(13)
    expect(points[0]).toEqual(line[0])
  })

  test('spacing is metres on the ground, not degrees', () => {
    // Longitude degrees are shorter away from the equator, so the same span
    // must plant the same number of trees whatever the latitude.
    const far: Array<[number, number]> = [
      [-73.97, 40.76],
      [-73.97, 40.7609],
    ]
    const east = walkLine(line, 10).length
    const north = walkLine(far, 10).length
    expect(Math.abs(east - north)).toBeLessThanOrEqual(1)
  })

  test('a long row cannot swallow the whole instance budget', () => {
    const long: Array<[number, number]> = [
      [-73.97, 40.76],
      [-72.0, 40.76],
    ]
    expect(walkLine(long, 9).length).toBeLessThanOrEqual(400)
  })

  test('each tree along a row is drawn differently', () => {
    const feature = { properties: { id: 'way/1' } }
    const a = treeInstance(feature, -73.97, 40.76, 0)!
    const b = treeInstance(feature, -73.97, 40.76, 1)!
    expect(a.heading).not.toBe(b.heading)
    expect(a.height).not.toBe(b.height)
  })

  test('an empty geometry plants nothing', () => {
    expect(walkLine([])).toEqual([])
  })
})
