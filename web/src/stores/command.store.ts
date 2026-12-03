import { POI_STYLES } from '@/lib/map-style/build'
import { defineStore, storeToRefs } from 'pinia'
import { ASK_OPTION, FULL_SEARCH_OPTION, BROWSE_OPTION_PREFIX, RECENT_ASK_PREFIX, buildSearchSuggestions } from '@/services/search-suggestions.service'
import { recentSearchRoute } from '@/services/place/place-display'
import { computed, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { Command, CommandArgumentOption } from '@/types/command.types'
import type { Icon } from '@/types/app.types'
import { Locale } from '@/lib/i18n'
import { getPlaceRoute, getTransitStopRoute } from '@/lib/place/place-route'
import {
  ensureStopIndexAt,
  osmForStop,
} from '@/services/layers/features/portolan/portolan-stops'
import {
  Building2Icon,
  ChevronsRightIcon,
  CogIcon,
  CompassIcon,
  DoorOpenIcon,
  Grid2x2Icon,
  CornerUpRightIcon,
  DraftingCompassIcon,
  FrameIcon,
  BookmarkIcon,
  GlobeIcon,
  HelpCircleIcon,
  HistoryIcon,
  LanguagesIcon,
  LayersIcon,
  LayoutDashboardIcon,
  LibraryIcon,
  LogOutIcon,
  MapIcon,
  MapPinIcon,
  MountainSnowIcon,
  Move3dIcon,
  PaintbrushIcon,
  PaletteIcon,
  PanelsTopLeftIcon,
  RouteIcon,
  RulerIcon,
  SearchIcon,
  SettingsIcon,
  SunIcon,
  SunMoonIcon,
  TagIcon,
  TelescopeIcon,
  TerminalIcon,
  TreePineIcon,
  MessageCircleQuestionIcon,
  LeafIcon,
} from 'lucide-vue-next'
import { allColors, useThemeStore, allRadii, uiThemes, type UiTheme } from '@/stores/theme.store'
import { useMapStore } from '@/stores/map.store'
import { usePowerStore } from '@/stores/power.store'
import { POWER_SAVERS } from '@/lib/power/power-saver'
import type { PowerSaver } from '@/types/power.types'
import { useAppStore } from '@/stores/app.store'
import { useMapService } from '@/services/map/map.service'

import { useI18n } from 'vue-i18n'
import { useAuthService } from '@/services/auth.service'
import { PermissionId } from '@/types/auth.types'
import {
  ControlVisibility,
  ENGINE_PROJECTIONS,
  GridSnapMode,
  MAP_STYLE_IDS,
  MAP_STYLE_NAMES,
  type MapStyleId,
  MapEngine,
  ShadowMode,
  UnitSystem,
  type MapControlSettings,
} from '@/types/map.types'
import { useSearchService } from '@/services/search.service'
import { useCommandService } from '@/services/command.service'
import { getCategoryColor } from '@/services/place/place-colors'
import type { PlaceCategory } from '@/types/place.types'
import { useCategoryStore } from '@/stores/category.store'
import { useRecentsStore } from '@/stores/recents.store'
import {
  recentPlaceIdentity,
  recentSearchIdentity,
  type RecentSearchEntry,
  type RecentPlaceEntry,
} from '@/lib/recents'
import { useBookmarksStore } from '@/stores/library/bookmarks.store'
import { getBookmarkPlaceId } from '@/lib/place/place-route'
import { frequentChipMeta } from '@/lib/frequents'
import { COMMON_CATEGORIES } from '@/lib/place/common-categories'
import { createBrandResultsRoute, createSearchResultsRoute } from '@/lib/search/search-result'
import { appEventBus } from '@/lib/event-bus'

import { AppRoute } from '@/router'
import ColorCommandArgumentOption from '@/components/palette/custom-items/ColorCommandArgumentOption.vue'
import { useAskStore } from '@/stores/ask.store'
import { isAskOffered } from '@/lib/ask/ask-access'

export enum CommandName {
  SEARCH = 'search',
  ASK = 'ask',
  GOTO = 'goto',
  TOGGLE_THEME = 'toggleTheme',
  UPDATE_THEME_COLOR = 'updateThemeColor',
  UPDATE_THEME_RADIUS = 'updateThemeRadius',
  UPDATE_UI_THEME = 'updateUiTheme',
  CHOOSE_MAP_ENGINE = 'chooseMapEngine',
  MAP_PROJECTION = 'mapProjection',
  MAP_STYLE = 'mapStyle',
  TOGGLE_CAMERA_POSITION = 'toggleCameraPosition',
  OPEN_HOTKEYS_MENU = 'openHotkeysMenu',
  UPDATE_LANGUAGE = 'updateLanguage',
  TOGGLE_3D_BUILDINGS = 'toggle3dBuildings',
  TOGGLE_3D_TERRAIN = 'toggle3dTerrain',
  TOGGLE_3D_OBJECTS = 'toggle3dObjects',
  MAP_SHADOWS = 'mapShadows',
  TOGGLE_HD_ROADS = 'toggleHdRoads',
  TOGGLE_INDOOR_MAPS = 'toggleIndoorMaps',
  TOGGLE_MAP_LABELS = 'toggleMapLabels',
  TOGGLE_MAP_CONTROL = 'toggleMapControl',
  PLACE_ICON_STYLE = 'placeIconStyle',
  TOGGLE_NORTH_UP_SNAP = 'toggleNorthUpSnap',
  GRID_SNAP = 'gridSnap',
  UPDATE_UNIT_SYSTEM = 'updateUnitSystem',
  BATTERY_SAVER = 'batterySaver',
  SIGN_OUT = 'signOut',
}

// TODO: Move command options to separate file

// Destinations that open without params. Individual settings pages are
// already searchable from the top-level palette. Built lazily because the
// router imports this store, so AppRoute is undefined at module load.
const gotoPages = (): {
  route: AppRoute
  key: string
  icon: Icon
  library?: boolean
}[] => [
  { route: AppRoute.MAP, key: 'map', icon: MapIcon },
  { route: AppRoute.DASHBOARD, key: 'dashboard', icon: LayoutDashboardIcon },
  { route: AppRoute.DIRECTIONS, key: 'directions', icon: CornerUpRightIcon },
  {
    route: AppRoute.LIBRARY_COLLECTIONS,
    key: 'collections',
    library: true,
    icon: LibraryIcon,
  },
  {
    route: AppRoute.LIBRARY_ROUTES,
    key: 'routes',
    library: true,
    icon: RouteIcon,
  },
  {
    route: AppRoute.LIBRARY_TRIPS,
    key: 'trips',
    library: true,
    icon: BookmarkIcon,
  },
  {
    route: AppRoute.LIBRARY_LAYERS,
    key: 'layers',
    library: true,
    icon: LayersIcon,
  },
  {
    route: AppRoute.LIBRARY_CANVASES,
    key: 'canvases',
    library: true,
    icon: FrameIcon,
  },
  { route: AppRoute.LOOKOUT, key: 'lookout', icon: TelescopeIcon },
  { route: AppRoute.TIMELINE, key: 'timeline', icon: HistoryIcon },
  { route: AppRoute.SETTINGS, key: 'settings', icon: SettingsIcon },
]

type MapLabel = 'poiLabels' | 'roadLabels' | 'transitLabels' | 'placeLabels'
const MAP_LABELS: MapLabel[] = ['poiLabels', 'roadLabels', 'transitLabels', 'placeLabels']

type MapControl = Exclude<keyof MapControlSettings, 'camera'>
const MAP_CONTROLS: MapControl[] = ['zoom', 'compass', 'scale', 'streetView', 'locate', 'weather']

const GRID_SNAP_LABELS: Record<GridSnapMode, string> = {
  [GridSnapMode.OFF]: 'gridSnapModeOff',
  [GridSnapMode.NORTH_UP]: 'gridSnapModeNorthUp',
  [GridSnapMode.ALL]: 'gridSnapModeAll',
}

export const useCommandStore = defineStore('command', () => {
  const router = useRouter()
  const themeStore = useThemeStore()
  const { setAccentColor, setRadius, setUiTheme, toggleDark } = themeStore
  const power = usePowerStore()
  const authService = useAuthService()
  const mapService = useMapService()

  const { t, locale } = useI18n()
  const placeSearchService = useSearchService()

  const mapStore = useMapStore()
  const { settings, controlSettings } = storeToRefs(mapStore)
  const { unitSystem } = storeToRefs(useAppStore())

  const labelToggles: Record<MapLabel, () => void> = {
    poiLabels: mapService.togglePoiLabels,
    roadLabels: mapService.toggleRoadLabels,
    transitLabels: mapService.toggleTransitLabels,
    placeLabels: mapService.togglePlaceLabels,
  }

  function shownState(shown: boolean) {
    return t(`palette.toggleState.${shown ? 'shown' : 'hidden'}`)
  }

  function toggleCommand(
    id: CommandName,
    icon: Icon,
    action: () => void,
    engine?: MapEngine[],
  ): Command {
    return {
      id,
      category: 'map',
      name: t(`palette.commands.${id}.name`),
      description: t(`palette.commands.${id}.description`),
      keywords: t(`palette.commands.${id}.keywords`),
      icon,
      engine,
      action,
    }
  }

  function commandIsAvailable(command: Command) {
    if (command.isAvailable && !command.isAvailable()) return false
    return !command.engine || command.engine.includes(settings.value.engine)
  }

  function getCommand(id: string) {
    const command = commands.value.find(c => c.id === id)!

    if (commandIsAvailable(command)) {
      return command
    }

    return null
  }

  function useCommand(id: string) {
    return computed(() => getCommand(id))
  }

  function getCommandArgumentOptions(
    commandId: CommandName,
    argumentId: string,
  ): CommandArgumentOption[] | undefined {
    const command = getCommand(commandId)
    if (!command) return

    const items = command.arguments
      ?.find(arg => arg.id === argumentId)
      ?.getItems()
    return items as CommandArgumentOption[]
  }

  const commands = computed<Command[]>(() => {
    return [
      {
        id: CommandName.SEARCH,
        name: t('palette.commands.search.name'),
        description: t('palette.commands.search.description'),
        hotkey: ['/'],
        icon: SearchIcon,
        keywords: t('palette.commands.search.keywords'),
        action: async (itemId: string) => {
          // Re-running a recent search — navigate; Search.vue records the
          // committed query (single choke-point for all text searches).
          if (
            typeof itemId === 'string' &&
            itemId.startsWith('recent-search:')
          ) {
            const q = itemId.slice('recent-search:'.length)
            router.push({
              name: AppRoute.SEARCH_RESULTS,
              query: { q },
            })
            return
          }

          if (itemId.startsWith(RECENT_ASK_PREFIX)) {
            const { q, thread } = JSON.parse(decodeURIComponent(itemId.slice(RECENT_ASK_PREFIX.length)))
            router.push(recentSearchRoute({ kind: 'ask', query: q, threadId: thread, at: 0 }))
            return
          }

          if (itemId === ASK_OPTION) {
            const { currentSearchQuery } = useCommandService()
            router.push({
              name: AppRoute.ASK,
              query: { q: currentSearchQuery.value },
            })
            return
          }

          if (itemId.startsWith(BROWSE_OPTION_PREFIX)) {
            await router.push(createSearchResultsRoute(
              JSON.parse(decodeURIComponent(itemId.slice(BROWSE_OPTION_PREFIX.length))),
            ))
            return
          }

          if (itemId === FULL_SEARCH_OPTION) {
            const { currentSearchQuery } = useCommandService()
            router.push({
              name: AppRoute.SEARCH_RESULTS,
              query: { q: currentSearchQuery.value },
            })
            return
          }

          if (itemId.startsWith('category:')) {
            const categoryId = itemId.replace('category:', '')
            const categoryStore = useCategoryStore()

            // Look up for optional enrichment (name, icon color), but navigate
            // regardless — categoryId alone is enough for Search.vue to work.
            // The curated list is the second source because the registry is
            // capped at 1000 presets and most everyday categories fall past it;
            // without this a shortcut lands on a title derived from its preset
            // id ("Wlan" for internet_access/wlan).
            const category = categoryStore.getCategoryById(categoryId)
            const common = COMMON_CATEGORIES.find(c => c.id === categoryId)
            const name = category?.name ?? (common ? t(common.labelKey) : undefined)
            const iconCategory = category?.iconCategory ?? common?.category
            await router.push(createSearchResultsRoute({
              categoryId,
              categoryName: name,
              categoryIconCategory: iconCategory,
            }))
          } else if (itemId.startsWith('brand:')) {
            // Payload carries the brand key + original-cased name (needed to
            // browse name-only brands, whose OSM tag value is case-sensitive).
            const payload = JSON.parse(
              decodeURIComponent(itemId.slice('brand:'.length)),
            )
            await router.push(createBrandResultsRoute(payload.key, payload.name))
          } else if (itemId.startsWith('transit-stop:')) {
            // A GTFS-only stop. Barrelman already skipped stops portolan
            // matched to OSM, but the client-side index is re-checked here —
            // it may be fresher than the server's — before falling back to a
            // name+coords place view with the transit widget expanded.
            const payload = JSON.parse(
              decodeURIComponent(itemId.slice('transit-stop:'.length)),
            )
            await ensureStopIndexAt(payload.lat, payload.lng)
            const osm = osmForStop(
              payload.feedOnestopId,
              payload.stopId,
              payload.lat,
              payload.lng,
            )
            if (osm) {
              const [type, id] = osm.split('/')
              router.push({
                name: AppRoute.PLACE,
                params: { type, id },
                query: { complex: '1' },
              })
            } else {
              router.push(getTransitStopRoute(payload.name, payload.lat, payload.lng))
            }
          } else {
            // Regular place navigation (transit-route/ ids resolve to the
            // transit route detail view inside getPlaceRoute).
            const route = getPlaceRoute(itemId)
            router.push(route)
          }
        },
        arguments: [
          {
            id: 'places',
            name: t('palette.commands.search.arguments.places.name'),
            type: 'string',
            getItems: buildSearchSuggestions,
          },
        ],
      },
      {
        id: CommandName.ASK,
        name: t('palette.commands.ask.name'),
        description: t('palette.commands.ask.description'),
        keywords: t('palette.commands.ask.keywords'),
        icon: MessageCircleQuestionIcon,
        isAvailable: () => isAskOffered(useAskStore().access),
        action: () => router.push({ name: AppRoute.ASK }),
      },
      {
        id: CommandName.GOTO,
        name: t('palette.commands.goto.name'),
        description: t('palette.commands.goto.description'),
        hotkey: ['mod', 'g'],
        icon: ChevronsRightIcon,
        action: (page: string) => {
          router.push({ name: page })
        },
        arguments: [
          {
            id: 'page',
            name: t('palette.commands.goto.arguments.page.name'),
            type: 'string',
            getItems() {
              return gotoPages().map(page => ({
                value: page.route,
                name: t(`palette.commands.goto.pages.${page.key}`),
                description: page.library ? t('library.title') : undefined,
                icon: page.icon,
              }))
            },
          },
        ],
      },
      {
        id: CommandName.TOGGLE_THEME,
        category: 'appearance',
        name: t('palette.commands.toggleTheme.name'),
        description: t('palette.commands.toggleTheme.description'),
        icon: SunMoonIcon,
        keywords: t('palette.commands.toggleTheme.keywords'),
        hotkey: ['t'],
        action: toggleDark,
      },
      {
        id: CommandName.UPDATE_THEME_COLOR,
        category: 'appearance',
        name: t('palette.commands.updateThemeColor.name'),
        description: t('palette.commands.updateThemeColor.description'),
        icon: PaletteIcon,
        keywords: t('palette.commands.updateThemeColor.keywords'),
        action: (color: string) => {
          setAccentColor(color as any)
        },
        arguments: [
          {
            id: 'color',
            name: t('palette.commands.updateThemeColor.arguments.color.name'),
            type: 'string',
            selected: () => themeStore.accentColor,
            customItemComponent: ColorCommandArgumentOption,
            getItems() {
              // TODO: This get called for each item, should be called once
              return allColors.map(color => ({
                value: color,
                name: t(`settings.appearance.appTheme.color.values.${color}`),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.UPDATE_THEME_RADIUS,
        category: 'appearance',
        name: t('palette.commands.updateThemeRadius.name'),
        description: t('palette.commands.updateThemeRadius.description'),
        icon: DraftingCompassIcon,
        action: (radius: number) => {
          setRadius(radius)
        },
        arguments: [
          {
            id: 'radius',
            name: t('palette.commands.updateThemeRadius.arguments.radius.name'),
            type: 'number',
            selected: () => themeStore.radius,
            getItems() {
              return allRadii.map(radius => ({
                value: radius,
                name: `${radius} rem`,
              }))
            },
          },
        ],
      },
      {
        id: CommandName.UPDATE_UI_THEME,
        category: 'appearance',
        name: t('palette.commands.updateUiTheme.name'),
        description: t('palette.commands.updateUiTheme.description'),
        keywords: t('palette.commands.updateUiTheme.keywords'),
        icon: PaintbrushIcon,
        action: (theme: UiTheme) => setUiTheme(theme),
        arguments: [
          {
            id: 'style',
            name: t('palette.commands.updateUiTheme.arguments.style.name'),
            type: 'string',
            selected: () => themeStore.uiTheme,
            getItems() {
              return uiThemes.map(theme => ({
                value: theme,
                name: t(`settings.appearance.appTheme.uiTheme.values.${theme}`),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.CHOOSE_MAP_ENGINE,
        category: 'map',
        name: t('palette.commands.chooseMapEngine.name'),
        description: t('palette.commands.chooseMapEngine.description'),
        icon: CogIcon,
        hotkey: ['e'],
        action: mapService.setMapEngine,
        arguments: [
          {
            id: 'engine',
            name: t('palette.commands.chooseMapEngine.arguments.engine.name'),
            type: 'string',
            selected: () => settings.value.engine,
            getItems() {
              const canUseMapbox = authService.hasPermission(PermissionId.PREMIUM_LAYERS)
              return [
                {
                  value: 'mapbox' as const,
                  name: t(
                    'palette.commands.chooseMapEngine.arguments.engine.values.mapbox.name',
                  ),
                  description: t(
                    'palette.commands.chooseMapEngine.arguments.engine.values.mapbox.description',
                  ),
                  premium: !canUseMapbox,
                },
                {
                  value: 'maplibre',
                  name: t(
                    'palette.commands.chooseMapEngine.arguments.engine.values.maplibre.name',
                  ),
                  description: t(
                    'palette.commands.chooseMapEngine.arguments.engine.values.maplibre.description',
                  ),
                },
              ]
            },
          },
        ],
      },
      {
        id: CommandName.MAP_PROJECTION,
        category: 'map',
        name: t('palette.commands.mapProjection.name'),
        description: t('palette.commands.mapProjection.description'),
        icon: GlobeIcon,
        hotkey: ['p'],
        action: mapService.setMapProjection,
        arguments: [
          {
            id: 'projection',
            name: t('palette.commands.mapProjection.arguments.projection.name'),
            type: 'string',
            selected: () => settings.value.projection,
            getItems() {
              // Both engines project, but not into the same set of shapes.
              return ENGINE_PROJECTIONS[settings.value.engine].map(
                projection => ({
                  value: projection,
                  name: t(
                    `palette.commands.mapProjection.arguments.projection.values.${projection}`,
                  ),
                }),
              )
            },
          },
        ],
      },
      {
        id: CommandName.MAP_STYLE,
        category: 'map',
        name: t('palette.commands.mapStyle.name'),
        description: t('palette.commands.mapStyle.description'),
        keywords: t('palette.commands.mapStyle.keywords'),
        icon: MapIcon,
        engine: [MapEngine.MAPLIBRE],
        action: (style: MapStyleId) => mapStore.setMapStyle(style),
        arguments: [
          {
            id: 'style',
            name: t('palette.commands.mapStyle.arguments.style.name'),
            type: 'string',
            selected: () => settings.value.mapStyle,
            getItems() {
              return MAP_STYLE_IDS.map(style => ({
                value: style,
                name: MAP_STYLE_NAMES[style],
              }))
            },
          },
        ],
      },
      {
        id: CommandName.TOGGLE_CAMERA_POSITION,
        category: 'map',
        name: t('palette.commands.toggleCameraPosition.name'),
        description: t('palette.commands.toggleCameraPosition.description'),
        keywords: t('palette.commands.toggleCameraPosition.keywords'),
        icon: Move3dIcon,
        hotkey: ['c'],
        action: () => {
          controlSettings.value.camera =
            controlSettings.value.camera === ControlVisibility.ALWAYS
              ? ControlVisibility.NEVER
              : ControlVisibility.ALWAYS
        },
      },
      {
        id: CommandName.OPEN_HOTKEYS_MENU,
        name: t('palette.commands.openHotkeysMenu.name'),
        description: t('palette.commands.openHotkeysMenu.description'),
        keywords: t('palette.commands.openHotkeysMenu.keywords'),
        hotkey: ['h'],
        icon: HelpCircleIcon,
        action: () => {
          appEventBus.emit('hotkeys:open')
        },
      },
      {
        id: CommandName.UPDATE_LANGUAGE,
        name: t('palette.commands.updateLanguage.name'),
        description: t('palette.commands.updateLanguage.description'),
        keywords: t('palette.commands.updateLanguage.keywords'),
        icon: LanguagesIcon,
        action: (language: Locale) => {
          locale.value = language
        },
        arguments: [
          {
            id: 'language',
            name: t('palette.commands.updateLanguage.arguments.language.name'),
            type: 'string',
            selected: () => locale.value,
            getItems(): { value: Locale; name: string }[] {
              return [
                {
                  value: 'en-US',
                  name: 'English',
                },
                {
                  value: 'es-ES',
                  name: 'Español',
                },
              ]
            },
          },
        ],
      },
      toggleCommand(
        CommandName.TOGGLE_3D_BUILDINGS,
        Building2Icon,
        () => mapService.toggle3dBuildings(),
      ),
      toggleCommand(
        CommandName.TOGGLE_3D_TERRAIN,
        MountainSnowIcon,
        () => mapService.toggle3dTerrain(),
      ),
      toggleCommand(
        CommandName.TOGGLE_3D_OBJECTS,
        TreePineIcon,
        () => mapService.toggle3dObjects(),
        [MapEngine.MAPLIBRE],
      ),
      {
        id: CommandName.MAP_SHADOWS,
        category: 'map',
        name: t('palette.commands.mapShadows.name'),
        description: t('palette.commands.mapShadows.description'),
        keywords: t('palette.commands.mapShadows.keywords'),
        icon: SunIcon,
        engine: [MapEngine.MAPLIBRE],
        action: (mode: ShadowMode) => {
          settings.value.shadows = mode
        },
        arguments: [
          {
            id: 'mode',
            name: t('palette.commands.mapShadows.arguments.mode.name'),
            type: 'string',
            selected: () => settings.value.shadows,
            getItems() {
              return Object.values(ShadowMode).map(mode => ({
                value: mode,
                name: t(`settings.mapSettings.configuration.shadows.values.${mode}`),
              }))
            },
          },
        ],
      },
      toggleCommand(
        CommandName.TOGGLE_HD_ROADS,
        RouteIcon,
        () => mapService.toggleHdRoads(),
      ),
      toggleCommand(
        CommandName.TOGGLE_INDOOR_MAPS,
        DoorOpenIcon,
        () => mapService.toggleIndoorMaps(),
        [MapEngine.MAPBOX],
      ),
      {
        id: CommandName.TOGGLE_MAP_LABELS,
        category: 'map',
        name: t('palette.commands.toggleMapLabels.name'),
        description: t('palette.commands.toggleMapLabels.description'),
        keywords: t('palette.commands.toggleMapLabels.keywords'),
        icon: TagIcon,
        action: (label: MapLabel) => labelToggles[label](),
        arguments: [
          {
            id: 'label',
            name: t('palette.commands.toggleMapLabels.arguments.label.name'),
            type: 'string',
            getItems() {
              return MAP_LABELS.map(label => ({
                value: label,
                name: t(`settings.mapSettings.configuration.${label}`),
                description: shownState(settings.value[label]),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.TOGGLE_MAP_CONTROL,
        category: 'map',
        name: t('palette.commands.toggleMapControl.name'),
        description: t('palette.commands.toggleMapControl.description'),
        keywords: t('palette.commands.toggleMapControl.keywords'),
        icon: PanelsTopLeftIcon,
        action: (control: MapControl) => {
          controlSettings.value[control] =
            controlSettings.value[control] === ControlVisibility.NEVER
              ? ControlVisibility.ALWAYS
              : ControlVisibility.NEVER
        },
        arguments: [
          {
            id: 'control',
            name: t('palette.commands.toggleMapControl.arguments.control.name'),
            type: 'string',
            getItems() {
              return MAP_CONTROLS.map(control => ({
                value: control,
                name: t(`settings.mapSettings.controls.${control}`),
                description: shownState(
                  controlSettings.value[control] !== ControlVisibility.NEVER,
                ),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.PLACE_ICON_STYLE,
        category: 'map',
        name: t('palette.commands.placeIconStyle.name'),
        description: t('palette.commands.placeIconStyle.description'),
        keywords: t('palette.commands.placeIconStyle.keywords'),
        icon: MapPinIcon,
        engine: [MapEngine.MAPLIBRE],
        action: mapStore.setPoiStyle,
        arguments: [
          {
            id: 'style',
            name: t('palette.commands.placeIconStyle.arguments.style.name'),
            type: 'string',
            selected: () => settings.value.poiStyle,
            getItems() {
              return POI_STYLES.map(style => ({
                value: style,
                name: t(
                  `settings.mapSettings.style.poiStyle${style === 'badge' ? 'Badge' : 'Glyph'}`,
                ),
              }))
            },
          },
        ],
      },
      toggleCommand(
        CommandName.TOGGLE_NORTH_UP_SNAP,
        CompassIcon,
        () => mapService.toggleNorthUpSnap(),
      ),
      {
        id: CommandName.GRID_SNAP,
        category: 'map',
        name: t('palette.commands.gridSnap.name'),
        description: t('palette.commands.gridSnap.description'),
        keywords: t('palette.commands.gridSnap.keywords'),
        icon: Grid2x2Icon,
        action: (mode: GridSnapMode) => {
          settings.value.gridSnapMode = mode
        },
        arguments: [
          {
            id: 'mode',
            name: t('palette.commands.gridSnap.arguments.mode.name'),
            type: 'string',
            selected: () => settings.value.gridSnapMode,
            getItems() {
              return Object.values(GridSnapMode).map(mode => ({
                value: mode,
                name: t(`settings.mapSettings.rotation.${GRID_SNAP_LABELS[mode]}`),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.UPDATE_UNIT_SYSTEM,
        name: t('palette.commands.updateUnitSystem.name'),
        description: t('palette.commands.updateUnitSystem.description'),
        keywords: t('palette.commands.updateUnitSystem.keywords'),
        icon: RulerIcon,
        action: (system: UnitSystem) => {
          unitSystem.value = system
        },
        arguments: [
          {
            id: 'units',
            name: t('palette.commands.updateUnitSystem.arguments.units.name'),
            type: 'string',
            selected: () => unitSystem.value,
            getItems() {
              return Object.values(UnitSystem).map(system => ({
                value: system,
                name: t(`settings.behavior.units.${system}`),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.BATTERY_SAVER,
        name: t('palette.commands.batterySaver.name'),
        description: t('palette.commands.batterySaver.description'),
        keywords: t('palette.commands.batterySaver.keywords'),
        icon: LeafIcon,
        action: (level: PowerSaver) => {
          power.choice = level
        },
        arguments: [
          {
            id: 'level',
            name: t('palette.commands.batterySaver.arguments.level.name'),
            type: 'string',
            selected: () => power.choice,
            getItems() {
              return POWER_SAVERS.map(level => ({
                value: level,
                name: t(`settings.behavior.batterySaver.values.${level}`),
              }))
            },
          },
        ],
      },
      {
        id: CommandName.SIGN_OUT,
        name: t('palette.commands.signOut.name'),
        description: t('palette.commands.signOut.description'),
        keywords: t('palette.commands.signOut.keywords'),
        icon: LogOutIcon,
        action: authService.confirmAndSignOut,
      },
    ]
  })

  const contextualOwners = shallowRef(new Map<symbol, Command[]>())
  const contextualCommands = computed(() =>
    [...contextualOwners.value.values()].flat(),
  )

  function setContextualCommands(owner: symbol, list: Command[]) {
    contextualOwners.value = new Map(contextualOwners.value).set(owner, list)
  }

  function clearContextualCommands(owner: symbol) {
    const next = new Map(contextualOwners.value)
    next.delete(owner)
    contextualOwners.value = next
  }

  return {
    commandIsAvailable,
    getCommand,
    useCommand,
    getCommandArgumentOptions,
    commands,
    contextualCommands,
    setContextualCommands,
    clearContextualCommands,
  }
})
