import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import { defineComponent, nextTick } from 'vue'
import { createI18n } from 'vue-i18n'
import { createMemoryHistory, createRouter } from 'vue-router'
import RouteDialog from './RouteDialog.vue'

const page = defineComponent({ template: '<div />' })
const dialog = defineComponent({
  props: { open: Boolean },
  template: '<div v-if="open" role="dialog"><slot /></div>',
})

async function setup(path: string) {
  const router = createRouter({
    history: createMemoryHistory(),
    routes: [
      { path: '/', name: 'map', component: page },
      {
        path: '/settings/appearance',
        meta: { dialog: true },
        components: { default: page, dialogContent: { template: '<p>Appearance</p>' } },
      },
    ],
  })
  await router.push(path)
  const wrapper = mount(RouteDialog, {
    global: {
      plugins: [router, createI18n({ legacy: false, locale: 'en', messages: { en: { settings: { title: 'Settings' } } } })],
      stubs: { Dialog: dialog, DialogContent: { template: '<div><slot /></div>' }, DialogTitle: true },
    },
  })
  return { router, wrapper }
}

describe('Settings route dialog', () => {
  it('opens a direct link even if the route resolved before the shell mounted', async () => {
    const { wrapper } = await setup('/settings/appearance')
    expect(wrapper.get('[role=dialog]').text()).toBe('Appearance')
    wrapper.unmount()
  })

  it('does not open an empty modal if navigation fails, and keeps Settings on cancelled exit', async () => {
    const { wrapper, router } = await setup('/')
    const unblock = router.beforeResolve(() => false)
    await router.push('/settings/appearance')
    expect(wrapper.find('[role=dialog]').exists()).toBe(false)
    unblock()
    await router.push('/settings/appearance')
    expect(wrapper.get('[role=dialog]').text()).toBe('Appearance')
    router.beforeResolve(() => false)
    await router.push('/')
    await nextTick()
    expect(wrapper.get('[role=dialog]').text()).toBe('Appearance')
    wrapper.unmount()
  })
})
