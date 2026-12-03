import { describe, expect, it, vi } from 'vitest'
import { addImageDrawer, type MissingImageHost } from './missing-images'

function resolverHost() {
  const images = new Set<string>()
  let resolver: ((id: string) => void) | null = null
  const host = {
    hasImage: (id: string) => images.has(id),
    setMissingStyleImageResolver: vi.fn((r: ((id: string) => void) | null) => (resolver = r)),
    on: vi.fn(),
    off: vi.fn(),
  }
  return { host, images, ask: (id: string) => resolver?.(id) }
}

describe('addImageDrawer', () => {
  it('lets every drawer answer through the one resolver', () => {
    const { host, images, ask } = resolverHost()
    addImageDrawer(host, id => id.startsWith('blt-') && images.add(id))
    addImageDrawer(host, id => id.startsWith('poi|') && images.add(id))

    ask('blt-0062CF--A')
    ask('poi|badge-cafe')

    expect(host.setMissingStyleImageResolver).toHaveBeenCalledTimes(1)
    expect(images).toEqual(new Set(['blt-0062CF--A', 'poi|badge-cafe']))
    expect(host.on).not.toHaveBeenCalled()
  })

  it('stops asking a drawer once the first one has added the image', () => {
    const { host, images, ask } = resolverHost()
    const second = vi.fn()
    addImageDrawer(host, id => images.add(id))
    addImageDrawer(host, second)
    ask('blt-x')
    expect(second).not.toHaveBeenCalled()
  })

  it('stops asking a drawer once it is removed', () => {
    const { host, ask } = resolverHost()
    const draw = vi.fn()
    const remove = addImageDrawer(host, draw)
    remove()
    ask('blt-x')
    expect(draw).not.toHaveBeenCalled()
  })

  it('answers through the event on an engine without a resolver', () => {
    const images = new Set<string>()
    let listener: ((e: { id: string }) => void) | undefined
    const host: MissingImageHost = {
      hasImage: id => images.has(id),
      on: (_type, fn) => (listener = fn),
      off: vi.fn(),
    }
    const remove = addImageDrawer(host, id => images.add(id))
    listener?.({ id: 'dots-2A7AB8@0' })
    expect(images.has('dots-2A7AB8@0')).toBe(true)
    remove()
    expect(host.off).toHaveBeenCalledWith('styleimagemissing', listener)
  })
})
