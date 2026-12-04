import { createSharedComposable, useNow } from '@vueuse/core'

/** One ticking clock for every vehicle marker's "updated N seconds ago". */
export const useVehicleClock = createSharedComposable(() => useNow({ interval: 1000 }))
