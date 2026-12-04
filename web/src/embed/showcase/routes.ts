/** Saved routes in the library, around the lakes of Minneapolis. */
import { defineAsyncComponent, h } from 'vue'
import { useAppStore } from '@/stores/app.store'
import { UnitSystem } from '@/types/map.types'
import type { Route } from '@/types/routes.types'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const RouteCard = defineAsyncComponent(() => import('@/components/library/routes/RouteCard.vue'))

const STAMP = '2026-11-01T00:00:00.000Z'
const MILE = 1609.344

function route(fields: Partial<Route> & Pick<Route, 'id' | 'name' | 'mode' | 'distance'>): Route {
  return {
    userId: 'me',
    scheme: 'server-key',
    isPublic: false,
    createdAt: STAMP,
    updatedAt: STAMP,
    ...fields,
  }
}

const routes: Route[] = [
  route({ id: 'chain', name: 'Chain of Lakes', mode: 'cycling', distance: 13 * MILE, scheme: 'user-e2ee', description: 'Sunday mornings' }),
  route({ id: 'bde-maka-ska', name: 'Around Bde Maka Ska', mode: 'walking', distance: 3.2 * MILE, description: 'Loop' }),
  route({ id: 'stone-arch', name: 'Stone Arch Bridge', mode: 'walking', distance: 1.8 * MILE, description: 'Loop' }),
]

export default {
  render: () => {
    // Minneapolis, so miles. Storage is in memory: this sets nothing beyond this page.
    useAppStore().unitSystem = UnitSystem.IMPERIAL
    return () =>
      h(
        'div',
        { class: 'flex flex-col gap-1' },
        routes.map((r) => h(RouteCard, { key: r.id, route: r })),
      )
  },
} satisfies ShowcaseEntry
