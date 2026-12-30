import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createI18n } from 'vue-i18n'
import { ref } from 'vue'
import ViewUnavailable from './ViewUnavailable.vue'

const { replace, route, guidance } = vi.hoisted(() => ({
  replace: vi.fn(),
  route: { query: { from: '/settings/appearance?tab=map#style' } },
  guidance: { isActive: false },
}))
vi.mock('vue-router', () => ({ useRoute: () => route, useRouter: () => ({ replace }) }))
vi.mock('@/stores/guidance/guidance.store', () => ({ useGuidanceStore: () => guidance }))
const offline = ref(false)
let reconnect: () => void
vi.mock('@/composables/useConnectivity', () => ({
  useConnectivity: () => ({
    isOffline: offline,
    onReconnected: (fn: () => void) => { reconnect = fn },
    checkNow: vi.fn(),
  }),
}))

function setup() {
  return mount(ViewUnavailable, {
    global: {
      plugins: [createI18n({
        legacy: false,
        locale: 'en',
        messages: { en: { offline: { viewUnavailable: {
          title: 'Unavailable', description: 'Save your work', guidance: 'Finish navigation', reload: 'Reload app',
        } } } },
      })],
    },
  })
}

afterEach(() => {
  guidance.isActive = false
  route.query.from = '/settings/appearance?tab=map#style'
  vi.restoreAllMocks()
})

describe('unavailable view', () => {
  it('only reloads when requested, preserving the intended page', async () => {
    const assign = vi.spyOn(window.location, 'assign').mockImplementation(() => {})
    const wrapper = setup()
    reconnect()
    expect(replace).toHaveBeenCalledWith(route.query.from)
    expect(assign).not.toHaveBeenCalled()
    await wrapper.get('button').trigger('click')
    expect(assign).toHaveBeenCalledWith(route.query.from)
    wrapper.unmount()
  })

  it('does not offer to reload during active guidance', () => {
    guidance.isActive = true
    const wrapper = setup()
    expect(wrapper.text()).toContain('Finish navigation')
    expect(wrapper.find('button').exists()).toBe(false)
    wrapper.unmount()
  })

  it.each(['//example.org', '/\\example.org', 'https://example.org', '/a/..//example.org'])(
    'does not send a user to %s from a recovery link',
    async from => {
      const assign = vi.spyOn(window.location, 'assign').mockImplementation(() => {})
      route.query.from = from
      const wrapper = setup()
      await wrapper.get('button').trigger('click')
      expect(assign).toHaveBeenCalledWith('/')
      wrapper.unmount()
    },
  )
})
