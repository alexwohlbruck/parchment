import { describe, expect, it, vi } from 'vitest'
import { defineComponent, h, nextTick, ref } from 'vue'
import { mount } from '@vue/test-utils'

const connectivity = vi.hoisted(() => ({ reconnect: () => {}, offline: { value: false } }))
vi.mock('@/composables/useConnectivity', async () => {
  const { ref } = await import('vue')
  const isOffline = ref(false)
  connectivity.offline = isOffline
  return {
    useConnectivity: () => ({
      isOffline,
      onReconnected: (fn: () => void) => {
        connectivity.reconnect = fn
      },
    }),
  }
})

import { useLibraryList } from './useLibraryList'

function mountList(items: unknown[], fetch: () => Promise<unknown>) {
  const list = ref(items)
  let state!: ReturnType<typeof useLibraryList>
  mount(
    defineComponent({
      setup() {
        state = useLibraryList(list, fetch)
        return () => h('div')
      },
    }),
  )
  return { list, state }
}

describe('useLibraryList', () => {
  it('is loading until the first fetch settles, then empty when nothing came back', async () => {
    let done!: () => void
    const { state } = mountList([], () => new Promise<void>((resolve) => (done = resolve)))

    expect(state.loading.value).toBe(true)
    expect(state.showEmptyState.value).toBe(false)
    done()
    await nextTick()
    await nextTick()
    expect(state.loading.value).toBe(false)
    expect(state.showEmptyState.value).toBe(true)
  })

  it('shows cached items straight away instead of a loading state', () => {
    const { state } = mountList([{}], () => new Promise(() => {}))
    expect(state.loading.value).toBe(false)
    expect(state.showEmptyState.value).toBe(false)
  })

  it('calls an empty list offline, not empty, and fetches again on reconnect', async () => {
    const fetch = vi.fn(async () => {})
    const { state } = mountList([], fetch)
    await nextTick()
    await nextTick()
    connectivity.offline.value = true
    expect(state.showOffline.value).toBe(true)

    connectivity.reconnect()
    expect(fetch).toHaveBeenCalledTimes(2)
    connectivity.offline.value = false
  })
})
