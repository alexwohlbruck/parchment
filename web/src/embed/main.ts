/**
 * The embeddable map: the real engine, and nothing else.
 *
 * A second Vite entry (`embed.html`), not a route in the app. A route would
 * boot the whole app first: auth, sync, realtime, geolocation, the service
 * worker, onboarding, every view's chunk prefetched. The map needs none of
 * that, and a page that frames it should not pay for it. What it does need is
 * what `useMapService` reaches for: Pinia, i18n and a router.
 *
 * See `protocol.ts` for how a host page drives it.
 */
// Must stay first: it swaps out localStorage before any store reads it.
import './memory-storage'

import { createApp } from 'vue'
import { createPinia } from 'pinia'
import { i18n } from '@/lib/i18n'
// The app's own stylesheets and faces, in the app's order (src/main.ts), so
// anything the map draws in HTML — labels, markers, popups — is set exactly
// as it is in the app. The embed is meant to be indistinguishable from it.
import '@/styles/app.css'
import '@fontsource/geist-sans/400.css'
import '@fontsource/geist-sans/500.css'
import '@fontsource/geist-sans/600.css'
import '@fontsource/geist-sans/700.css'
import '@fontsource/geist-mono/400.css'
import '@fontsource/geist-mono/500.css'
import '@fontsource/im-fell-english/400.css'
import '@fontsource/im-fell-english/400-italic.css'
import '@morev/vue-transitions/styles'
import '@/styles/themes.css'
import '@/styles/ui-parchment.css'
import '@/styles/map-canvas.css'
import router from './router'
import { loadShowcase } from './showcase-loader'

// `view=component` shows one app component (see components.ts) instead of
// the map, and never starts the map at all. Each view is its own chunk: the
// map does not download the showcases' components, nor a showcase the map.
const params = new URLSearchParams(location.search)
const root =
  params.get('view') === 'component'
    ? Promise.all([import('./ComponentView.vue'), loadShowcase(params.get('name') ?? '')]).then(
        ([m, entry]) => createApp(m.default, { entry }),
      )
    : import('./EmbedApp.vue').then((m) => createApp(m.default))

void root.then(mount)

function mount(app: ReturnType<typeof createApp>) {
  app.use(createPinia())
  app.use(router)
  app.use(i18n)

  app.mount('#app')
}
