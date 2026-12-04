/**
 * The turn-by-turn banner: distance, the street, its lanes and what comes
 * next. A right onto Sunset Boulevard in Hollywood, in miles and feet.
 */
import { defineAsyncComponent, h } from 'vue'
import type { ShowcaseEntry } from '@/embed/showcase-loader'
import { lanes, progress } from './fixtures/maneuver'

const ManeuverBanner = defineAsyncComponent(() => import('@/components/guidance/ManeuverBanner.vue'))

export default {
  // The card the banner sits on in navigation, with room for its shadow.
  render: () => () =>
    h('div', { class: 'px-4 pt-4 pb-8' }, [
      h('div', { class: 'nav-card overflow-hidden' }, [
        h(ManeuverBanner, {
          progress,
          status: 'navigating',
          destination: 'Hollywood Palladium',
          metric: false,
          lanes,
          instruction: null,
        }),
      ]),
    ]),
} satisfies ShowcaseEntry
