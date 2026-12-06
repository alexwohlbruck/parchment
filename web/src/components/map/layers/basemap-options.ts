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
    /** i18n key of its name. */
    name: string
    icon: Icon
  }
} = {
  standard: {
    name: 'layers.selector.basemaps.standard',
    icon: Globe2Icon,
  },
  hybrid: {
    name: 'layers.selector.basemaps.hybrid',
    icon: BlendIcon,
  },
  satellite: {
    name: 'layers.selector.basemaps.aerial',
    icon: SatelliteIcon,
  },
}
