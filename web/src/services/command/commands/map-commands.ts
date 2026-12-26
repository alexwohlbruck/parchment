import { POI_STYLES } from '@/lib/map-style/build'
import { Command } from '@/types/command.types'
import type { Icon } from '@/types/app.types'
import {
  Building2Icon,
  CogIcon,
  CompassIcon,
  DoorOpenIcon,
  Grid2x2Icon,
  GlobeIcon,
  MapIcon,
  MapPinIcon,
  MountainSnowIcon,
  Move3dIcon,
  PanelsTopLeftIcon,
  RouteIcon,
  SunIcon,
  TagIcon,
  TreePineIcon,
} from 'lucide-vue-next'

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
  type MapControlSettings,
} from '@/types/map.types'

import { CommandName } from '@/lib/command/command-name'
import type { CommandContext } from './command-context'

type MapLabel = 'poiLabels' | 'roadLabels' | 'transitLabels' | 'placeLabels'
const MAP_LABELS: MapLabel[] = [
  'poiLabels',
  'roadLabels',
  'transitLabels',
  'placeLabels',
]

type MapControl = Exclude<keyof MapControlSettings, 'camera'>
const MAP_CONTROLS: MapControl[] = [
  'zoom',
  'compass',
  'scale',
  'streetView',
  'locate',
  'weather',
]

const GRID_SNAP_LABELS: Record<GridSnapMode, string> = {
  [GridSnapMode.OFF]: 'gridSnapModeOff',
  [GridSnapMode.NORTH_UP]: 'gridSnapModeNorthUp',
  [GridSnapMode.ALL]: 'gridSnapModeAll',
}

export function mapCommands(context: CommandContext): Command[] {
  const { t, authService, mapService, mapStore, settings, controlSettings } =
    context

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

  return [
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
            const canUseMapbox = authService.hasPermission(
              PermissionId.PREMIUM_LAYERS,
            )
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
              ...(mapService.canUseImmersiveEngine.value
                ? [{
                    value: 'immersive' as const,
                    name: t('palette.commands.chooseMapEngine.arguments.engine.values.immersive.name'),
                    description: t('palette.commands.chooseMapEngine.arguments.engine.values.immersive.description'),
                  }]
                : []),
              ...(mapService.canUseResselEngine.value
                ? [{
                    value: 'ressel' as const,
                    name: t('palette.commands.chooseMapEngine.arguments.engine.values.ressel.name'),
                    description: t('palette.commands.chooseMapEngine.arguments.engine.values.ressel.description'),
                  }]
                : []),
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
      engine: [MapEngine.MAPLIBRE, MapEngine.RESSEL],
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
    toggleCommand(CommandName.TOGGLE_3D_BUILDINGS, Building2Icon, () =>
      mapService.toggle3dBuildings(),
    ),
    toggleCommand(CommandName.TOGGLE_3D_TERRAIN, MountainSnowIcon, () =>
      mapService.toggle3dTerrain(),
    ),
    toggleCommand(
      CommandName.TOGGLE_3D_OBJECTS,
      TreePineIcon,
      () => mapService.toggle3dObjects(),
      [MapEngine.MAPLIBRE, MapEngine.RESSEL],
    ),
    {
      id: CommandName.MAP_SHADOWS,
      category: 'map',
      name: t('palette.commands.mapShadows.name'),
      description: t('palette.commands.mapShadows.description'),
      keywords: t('palette.commands.mapShadows.keywords'),
      icon: SunIcon,
      engine: [MapEngine.MAPLIBRE, MapEngine.RESSEL],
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
              name: t(
                `settings.mapSettings.configuration.shadows.values.${mode}`,
              ),
            }))
          },
        },
      ],
    },
    toggleCommand(CommandName.TOGGLE_HD_ROADS, RouteIcon, () =>
      mapService.toggleHdRoads(),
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
    toggleCommand(CommandName.TOGGLE_NORTH_UP_SNAP, CompassIcon, () =>
      mapService.toggleNorthUpSnap(),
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
              name: t(
                `settings.mapSettings.rotation.${GRID_SNAP_LABELS[mode]}`,
              ),
            }))
          },
        },
      ],
    },
  ]
}
