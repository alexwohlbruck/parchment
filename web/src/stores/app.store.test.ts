import { beforeEach, describe, expect, it } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { useAppStore, type ManualBounds } from './app.store'

function areaWith(obstacles: Record<string, ManualBounds>) {
  const store = useAppStore()
  for (const [key, bounds] of Object.entries(obstacles)) {
    store.trackObstructingComponentWithKey(key, {})
    store.updateManualBounds(key, bounds)
  }
  return { map: store.visibleMapArea, ui: store.mapUIArea }
}

describe('app store visible map area', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    window.innerWidth = 1000
    window.innerHeight = 800
    window.dispatchEvent(new Event('resize'))
  })

  it('is the whole window when nothing covers the map', () => {
    expect(areaWith({}).map).toEqual({ x: 0, y: 0, width: 1000, height: 800 })
  })

  it('keeps the larger side of a left panel and of a bottom sheet', () => {
    const { map } = areaWith({
      panel: { x: 0, y: 0, width: 300, height: 800 },
      sheet: { x: 300, y: 600, width: 700, height: 200 },
    })
    expect(map).toEqual({ x: 300, y: 0, width: 700, height: 600 })
  })

  it('ignores obstacles outside the window', () => {
    const { map } = areaWith({
      off: { x: 1200, y: 0, width: 100, height: 100 },
      above: { x: 0, y: -50, width: 1000, height: 50 },
    })
    expect(map).toEqual({ x: 0, y: 0, width: 1000, height: 800 })
  })

  it('counts only navigation chrome toward the map UI area', () => {
    const { ui, map } = areaWith({
      desktopNav: { x: 0, y: 0, width: 80, height: 800 },
      panel: { x: 80, y: 0, width: 320, height: 800 },
    })
    expect(ui).toEqual({ x: 80, y: 0, width: 920, height: 800 })
    expect(map).toEqual({ x: 400, y: 0, width: 600, height: 800 })
  })
})
