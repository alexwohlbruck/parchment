import { Icon } from '@/types/app.types'
import { Basemap } from '@/types/map.types'
import { Globe2Icon, BlendIcon, SatelliteIcon } from 'lucide-vue-next'

/**
 * TODO:
 * Temporary file to store map data including basemaps, data sources, layers, and styles.
 * This will be store in our database in the future.
 */

export const basemaps: {
  [key in Basemap]: {
    name: string
    icon: Icon
  }
} = {
  standard: {
    name: 'Standard',
    icon: Globe2Icon,
  },
  hybrid: {
    name: 'Hybrid',
    icon: BlendIcon,
  },
  satellite: {
    name: 'Aerial',
    icon: SatelliteIcon,
  },
}
