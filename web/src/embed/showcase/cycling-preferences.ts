/** Cycling route preferences: safety against speed, hills, surfaces. */
import { defineAsyncComponent, h } from 'vue'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const RoutingModeFields = defineAsyncComponent(
  () => import('@/components/directions/preferences/RoutingModeFields.vue'),
)

export default {
  render: () => () => h(RoutingModeFields, { mode: 'biking', layout: 'compact' }),
} satisfies ShowcaseEntry
