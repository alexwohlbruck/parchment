import type { Ref } from 'vue'
import type { Router } from 'vue-router'
import type { useI18n } from 'vue-i18n'
import type { useThemeStore } from '@/stores/theme.store'
import type { useMapStore } from '@/stores/map/map.store'
import type { useMapStylesStore } from '@/stores/map-style/map-styles.store'
import type { usePowerStore } from '@/stores/power.store'
import type { useAuthService } from '@/services/auth/auth.service'
import type { useMapService } from '@/services/map/map.service'
import type { useSearchService } from '@/services/search/search.service'
import type {
  MapControlSettings,
  MapSettings,
  UnitSystem,
} from '@/types/map.types'

type I18n = ReturnType<typeof useI18n>

export interface CommandContext {
  router: Router
  t: I18n['t']
  locale: I18n['locale']
  themeStore: ReturnType<typeof useThemeStore>
  power: ReturnType<typeof usePowerStore>
  authService: ReturnType<typeof useAuthService>
  mapService: ReturnType<typeof useMapService>
  mapStore: ReturnType<typeof useMapStore>
  mapStylesStore: ReturnType<typeof useMapStylesStore>
  settings: Ref<MapSettings>
  controlSettings: Ref<MapControlSettings>
  unitSystem: Ref<UnitSystem>
  placeSearchService: ReturnType<typeof useSearchService>
}
