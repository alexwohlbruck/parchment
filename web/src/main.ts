import { createApp, effectScope, watchEffect } from 'vue'
import { createPinia } from 'pinia'
import { until } from '@vueuse/core'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { useGeolocationService } from '@/services/device/geolocation.service'
import { useAuthStore } from '@/stores/auth.store'
import { useAppStore } from '@/stores/app.store'
import { i18n, localeReady } from '@/lib/i18n'
import './styles/app.css'
import '@fontsource/geist-sans/400.css'
import '@fontsource/geist-sans/500.css'
import '@fontsource/geist-sans/600.css'
import '@fontsource/geist-sans/700.css'
import '@fontsource/geist-mono/400.css'
import '@fontsource/geist-mono/500.css'
import '@fontsource/im-fell-english/400.css'
import '@fontsource/im-fell-english/400-italic.css'
import App from './App.vue'
import router from './router'
import VueTransitions from '@morev/vue-transitions'
import { MotionPlugin } from '@vueuse/motion'
import VueVirtualScroller from 'vue-virtual-scroller'
import { initVaulChromeWorkaround } from '@/components/sheet/vaul-chrome-workaround'
import { setupPWA } from '@/lib/platform/pwa'
import { setMarkerAppContext } from '@/services/map/vue-marker'
import { prefetchRouteChunks } from '@/router/chunk-prefetch'
import '@/services/library/mutation-handlers'

import '@morev/vue-transitions/styles'
import '@/styles/themes.css'
import '@/styles/ui-parchment.css'

const app = createApp(App)
const pinia = createPinia()

app.use(router)
app.use(pinia)
app.use(i18n)
app.use(VueTransitions)
app.use(MotionPlugin)
app.use(VueVirtualScroller)
setMarkerAppContext(app._context)

initVaulChromeWorkaround()
// Dev-only GPX track simulator. Dynamically imported so `@/dev/` never enters
// the production graph. To remove the feature: delete this block and
// `web/src/dev/gpx-simulator/`.
if (import.meta.env.DEV) {
  void import('@/dev/gpx-simulator').then(({ install }) => install())
}

// Start geolocation as early as possible, but never prompt before there is an
// account or while onboarding (and its closing animation) is on screen.
effectScope().run(() => {
  const geolocation = useGeolocationService()
  const auth = useAuthStore()
  const appStore = useAppStore()
  watchEffect(() => geolocation.hold(!auth.me || auth.needsOnboarding || appStore.chromeHeld))
  geolocation.resume()
})

// An update would otherwise reload mid-trip and drop the navigation session.
void setupPWA({ beforeReload: () => until(() => useGuidanceStore(pinia).isActive).toBe(false).then(() => {}) })

await localeReady.catch(() => {})
app.mount('#app')

// Pull the lazily-loaded views in while there's a connection, so they can
// still be opened once there isn't.
prefetchRouteChunks(router)
