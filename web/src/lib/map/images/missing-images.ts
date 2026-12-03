/**
 * Images the map draws on demand, from more than one module.
 *
 * MapLibre takes a single resolver and waits for it before laying out the
 * symbols that asked; an image added from `styleimagemissing` comes too late
 * for that layout. So every drawer registers here and one resolver asks each.
 * Engines without a resolver (Mapbox) still answer through the event.
 */

/** Draws and adds `id` when it is one of the drawer's own; ignores the rest. */
export type ImageDrawer = (id: string) => void

export interface MissingImageHost {
  hasImage(id: string): boolean
  setMissingStyleImageResolver?(resolver: ((id: string) => void) | null): unknown
  on(type: 'styleimagemissing', listener: (e: { id: string }) => void): unknown
  off(type: 'styleimagemissing', listener: (e: { id: string }) => void): unknown
}

const drawersByMap = new WeakMap<MissingImageHost, Set<ImageDrawer>>()

/** Registers a drawer on the map; the returned function removes it. */
export function addImageDrawer(map: MissingImageHost, draw: ImageDrawer): () => void {
  if (typeof map.setMissingStyleImageResolver !== 'function') {
    const listener = (e: { id: string }) => {
      if (!map.hasImage(e.id)) draw(e.id)
    }
    map.on('styleimagemissing', listener)
    return () => map.off('styleimagemissing', listener)
  }

  let drawers = drawersByMap.get(map)
  if (!drawers) {
    const registered = new Set<ImageDrawer>()
    drawers = registered
    drawersByMap.set(map, registered)
    map.setMissingStyleImageResolver(id => {
      for (const drawer of registered) {
        if (map.hasImage(id)) return
        drawer(id)
      }
    })
  }
  drawers.add(draw)
  return () => drawers.delete(draw)
}
