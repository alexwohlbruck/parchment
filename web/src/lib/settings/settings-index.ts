import {
  MessageCircleQuestionIcon,
  BlocksIcon,
  CableIcon,
  CodeIcon,
  ServerCogIcon,
  CogIcon,
  FlagIcon,
  Contact2Icon,
  PaintbrushIcon,
  RouteIcon,
  UserRoundIcon,
} from 'lucide-vue-next'
import { PermissionId, type PermissionRule } from '@/types/auth.types'
import type { Icon } from '@/types/app.types'
import type { ThemeColor } from '@/lib/color/theme-color'
import { IntegrationScope } from '@/types/integrations.types'

// The settings index drives the in-page sub-navigation, the cross-tab
// settings search, the sidebar's top-level tabs, and the command palette
// entries. Every section here MUST also be rendered with the matching
// `id` prop on its <SettingsSection>, so URL hash navigation lands on
// the right element.
//
// Items are listed for searchability — they aren't separately anchored
// in the DOM, so navigating to one scrolls to the parent section.

export type SettingsItemDef = {
  titleKey: string
  descriptionKey?: string
  keywords?: string[]
}

export type SettingsSectionDef = {
  id: string
  titleKey: string
  descriptionKey?: string
  keywords?: string[]
  items?: SettingsItemDef[]
  to?: string
}

export type SettingsPageDef = {
  pageId: string
  to: string
  icon: Icon
  // Theme-palette accent for the mobile icon tile. Mirrors the colour
  // language used by place-category icons so the settings list looks like
  // it belongs to the same product, with light/dark-aware tints rendered
  // by ItemIcon.
  iconColor: ThemeColor
  permissions?: PermissionRule
  admin?: boolean
  integrationScope?: IntegrationScope
  sections: SettingsSectionDef[]
}

export const settingsIndex: SettingsPageDef[] = [
  {
    pageId: 'account',
    to: '/settings/account',
    icon: UserRoundIcon,
    iconColor: 'indigo',
    sections: [
      {
        id: 'user',
        titleKey: 'settings.account.user.title',
        keywords: ['name', 'email', 'sign out', 'profile', 'avatar'],
      },
      {
        id: 'subscription',
        titleKey: 'settings.billing.title',
        keywords: ['subscription', 'premium', 'billing', 'upgrade', 'plan', 'features', 'payment'],
      },
      {
        id: 'identity',
        titleKey: 'friends.identity.title',
        descriptionKey: 'friends.identity.configuredDescription',
        keywords: ['federation', 'handle', 'username', 'server', 'friends'],
        items: [
          {
            titleKey: 'friends.identity.username',
            descriptionKey: 'friends.identity.usernameDescription',
          },
          {
            titleKey: 'friends.identity.server',
            descriptionKey: 'friends.identity.serverDescription',
          },
        ],
      },
      {
        id: 'security',
        titleKey: 'friends.security.title',
        descriptionKey: 'friends.security.description',
        keywords: ['encryption', 'e2ee', 'private key', 'master key'],
        items: [
          {
            titleKey: 'friends.security.recoveryKey',
            descriptionKey: 'friends.security.recoveryKeyDescription',
            keywords: ['backup', 'restore'],
          },
          {
            titleKey: 'friends.security.rotateKeys',
            descriptionKey: 'friends.security.rotateKeysDescription',
            keywords: ['re-encrypt', 'rotate'],
          },
          {
            titleKey: 'friends.security.setupAnotherDevice',
            descriptionKey: 'friends.security.setupAnotherDeviceDescription',
            keywords: ['transfer', 'sync', 'qr code'],
          },
        ],
      },
      {
        id: 'sessions',
        titleKey: 'settings.account.sessions.title',
        keywords: ['devices', 'logout', 'sign out'],
      },
      {
        id: 'passkeys',
        titleKey: 'settings.account.passkeys.title',
        keywords: ['webauthn', 'biometric', 'security key'],
      },
      {
        id: 'import',
        titleKey: 'libraryImport.title',
        descriptionKey: 'libraryImport.description',
        keywords: ['google maps', 'apple maps', 'takeout', 'guide', 'migrate', 'lists', 'starred', 'saved places'],
      },
      {
        id: 'export',
        titleKey: 'dataExport.title',
        descriptionKey: 'dataExport.description',
        keywords: ['download', 'backup', 'takeout', 'gdpr', 'gpx', 'kml', 'geojson', 'zip'],
      },
      {
        id: 'blocked',
        titleKey: 'settings.account.blocked.title',
        keywords: ['block', 'unblock', 'mute', 'hide'],
      },
      {
        id: 'delete-account',
        titleKey: 'settings.account.deleteAccount.title',
        keywords: ['delete', 'remove', 'close account', 'erase', 'gdpr'],
      },
    ],
  },
  {
    pageId: 'behavior',
    to: '/settings/behavior',
    icon: CogIcon,
    iconColor: 'parchment',
    sections: [
      {
        id: 'language',
        titleKey: 'settings.behavior.language.title',
        keywords: ['locale', 'translation'],
      },
      {
        id: 'map-behavior',
        titleKey: 'settings.behavior.mapBehavior.title',
        keywords: [
          'mapbox',
          'maplibre',
          'projection',
          'globe',
          'mercator',
          'rotation',
          'snap',
        ],
        items: [
          {
            titleKey: 'settings.mapSettings.rotation.northUpSnap',
            descriptionKey: 'settings.mapSettings.rotation.northUpSnapDescription',
          },
          {
            titleKey: 'settings.mapSettings.rotation.gridSnap',
            descriptionKey: 'settings.mapSettings.rotation.gridSnapDescription',
          },
        ],
      },
      {
        id: 'location',
        titleKey: 'settings.mapSettings.location.title',
        items: [
          {
            titleKey: 'settings.mapSettings.location.startupLocation',
            descriptionKey:
              'settings.mapSettings.location.startupLocationDescription',
          },
          {
            titleKey: 'settings.mapSettings.location.locateFlySpeed',
            keywords: ['animation', 'fly to'],
          },
        ],
      },
      {
        id: 'floor-numbering',
        titleKey: 'settings.behavior.floorNumbering.title',
        keywords: ['floors', 'levels', 'ground floor'],
      },
      {
        id: 'units',
        titleKey: 'settings.behavior.units.title',
        keywords: ['metric', 'imperial', 'temperature', 'distance', 'speed'],
      },
      {
        id: 'battery-saver',
        titleKey: 'settings.behavior.batterySaver.title',
        keywords: ['battery', 'power', 'low power', 'energy', 'oled'],
        items: [
          { titleKey: 'settings.behavior.batterySaver.auto' },
        ],
      },
      {
        id: 'location-sharing',
        titleKey: 'settings.behavior.locationSharing.title',
        keywords: ['privacy', 'notify', 'check', 'friends', 'look'],
        items: [
          {
            titleKey: 'friends.looks.setting',
            descriptionKey: 'friends.looks.settingDescription',
          },
        ],
      },
      {
        id: 'home-screen',
        titleKey: 'settings.behavior.homeScreen.title',
        keywords: ['sheet', 'drawer', 'library', 'peek'],
      },
    ],
  },
  {
    pageId: 'navigation',
    to: '/settings/navigation',
    icon: RouteIcon,
    iconColor: 'teal',
    sections: [
      {
        id: 'modes',
        titleKey: 'settings.navigation.modes.title',
        descriptionKey: 'settings.navigation.modes.description',
        keywords: ['transit', 'bike', 'bike share', 'scooter', 'rideshare', 'driving', 'car'],
      },
      {
        id: 'trip-preference',
        titleKey: 'settings.navigation.tripPreference.title',
        keywords: ['sort', 'fastest', 'cheapest', 'transfers', 'walking', 'balanced'],
      },
      {
        id: 'routing',
        titleKey: 'settings.navigation.routing.title',
        keywords: ['routing engine', 'ferries', 'parking', 'vehicle location'],
      },
      {
        id: 'routing-walking',
        titleKey: 'settings.navigation.routing.modes.walking',
        keywords: ['hills', 'lit paths', 'walking speed', 'wheelchair'],
      },
      {
        id: 'routing-biking',
        titleKey: 'settings.navigation.routing.modes.biking',
        keywords: ['bike type', 'hills', 'surface', 'paved', 'cycling speed'],
      },
      {
        id: 'routing-transit',
        titleKey: 'settings.navigation.routing.modes.transit',
        keywords: ['walking distance', 'transfers', 'arrive early', 'buffer', 'wheelchair'],
      },
      {
        id: 'routing-driving',
        titleKey: 'settings.navigation.routing.modes.driving',
        keywords: ['highways', 'tolls', 'hov'],
      },
      {
        id: 'vehicles',
        titleKey: 'settings.vehicles.title',
        descriptionKey: 'settings.vehicles.description',
        keywords: ['car', 'bike', 'scooter', 'vehicle', 'parking', 'location'],
      },
      {
        id: 'guidance',
        titleKey: 'guidance.settings.title',
        keywords: ['camera', 'north up', 'heading up', '3d', 'look ahead', 'turn by turn', 'speed limit'],
      },
      {
        id: 'voice',
        titleKey: 'guidance.settings.voiceTitle',
        keywords: ['voice', 'speech', 'speaking speed'],
      },
      {
        id: 'location-marker',
        titleKey: 'guidance.vehicle.title',
        descriptionKey: 'guidance.vehicle.description',
        keywords: ['puck', 'arrow', 'car', 'color', 'marker'],
      },
    ],
  },
  {
    pageId: 'ask',
    to: '/settings/ask',
    icon: MessageCircleQuestionIcon,
    iconColor: 'violet',
    sections: [
      {
        id: 'ask',
        titleKey: 'settings.ask.title',
        keywords: ['ai', 'assistant', 'turn off', 'disable', 'questions'],
        items: [{ titleKey: 'settings.ask.enabled.title' }, { titleKey: 'settings.ask.suggest.title' }],
      },
      {
        id: 'ask-data',
        titleKey: 'settings.ask.data.title',
        keywords: ['location', 'privacy', 'web search', 'internet'],
        items: [{ titleKey: 'settings.ask.shareLocation.title' }, { titleKey: 'settings.ask.webSearch.title' }],
      },
      {
        id: 'ask-history',
        titleKey: 'settings.ask.history.title',
        keywords: ['conversations', 'threads', 'delete', 'expire', 'retention'],
        items: [{ titleKey: 'settings.ask.history.save.title' }, { titleKey: 'settings.ask.history.keep.title' }],
      },
      {
        id: 'ask-memory',
        titleKey: 'settings.ask.memory.title',
        keywords: ['remember', 'forget', 'facts', 'personalize'],
        items: [{ titleKey: 'settings.ask.memory.item' }],
      },
      {
        id: 'ask-key',
        titleKey: 'settings.ask.key.title',
        keywords: ['openrouter', 'api key', 'model'],
      },
    ],
  },
  {
    pageId: 'connections',
    to: '/settings/connections',
    icon: CableIcon,
    iconColor: 'cobalt',
    sections: [
      {
        id: 'assistants',
        titleKey: 'settings.connections.assistants.title',
        keywords: ['mcp', 'claude', 'chatgpt', 'ai', 'connector', 'assistant', 'oauth', 'connected apps'],
      },
      {
        id: 'access-tokens',
        titleKey: 'settings.auth.tokens.title',
        keywords: ['api key', 'token', 'access token', 'script', 'bearer'],
      },
      {
        id: 'developers',
        titleKey: 'settings.connections.developers.title',
        keywords: ['api', 'docs', 'documentation', 'rate limit', 'swagger'],
      },
    ],
  },
  {
    pageId: 'appearance',
    to: '/settings/appearance',
    icon: PaintbrushIcon,
    iconColor: 'magenta',
    sections: [
      {
        id: 'app-theme',
        titleKey: 'settings.appearance.appTheme.title',
        keywords: ['dark mode', 'light mode', 'color', 'accent'],
        items: [
          { titleKey: 'settings.appearance.appTheme.uiTheme.title', keywords: ['parchment', 'modern', 'chart'] },
          { titleKey: 'settings.appearance.appTheme.color.title' },
          { titleKey: 'settings.appearance.appTheme.radius.title' },
          { titleKey: 'settings.appearance.appTheme.theme.title' },
          {
            titleKey: 'settings.appearance.appTheme.uiScale.title',
            keywords: ['scale', 'zoom', 'text size', 'font size'],
          },
        ],
      },
      {
        id: 'configuration',
        titleKey: 'settings.mapSettings.configuration.title',
        items: [
          { titleKey: 'settings.mapSettings.configuration.3dObjects' },
          { titleKey: 'settings.mapSettings.configuration.3dTerrain' },
          {
            titleKey: 'settings.mapSettings.configuration.hdRoads',
            keywords: ['hd roads', 'turn arrows'],
          },
          {
            titleKey: 'settings.mapSettings.configuration.indoorMaps',
            descriptionKey:
              'settings.mapSettings.configuration.indoorMapsDescription',
          },
          { titleKey: 'settings.mapSettings.configuration.poiLabels' },
          { titleKey: 'settings.mapSettings.configuration.roadLabels' },
          { titleKey: 'settings.mapSettings.configuration.transitLabels' },
          { titleKey: 'settings.mapSettings.configuration.placeLabels' },
        ],
      },
      {
        id: 'controls',
        titleKey: 'settings.mapSettings.controls.title',
        items: [
          { titleKey: 'settings.mapSettings.controls.zoom' },
          { titleKey: 'settings.mapSettings.controls.compass' },
          { titleKey: 'settings.mapSettings.controls.scale' },
          { titleKey: 'settings.mapSettings.controls.streetView' },
          { titleKey: 'settings.mapSettings.controls.locate' },
          { titleKey: 'settings.mapSettings.controls.weather' },
          {
            titleKey: 'settings.mapSettings.controls.camera',
            descriptionKey: 'settings.mapSettings.controls.cameraDescription',
          },
        ],
      },
      {
        id: 'style',
        titleKey: 'settings.mapSettings.style.title',
        items: [
          { titleKey: 'settings.mapSettings.style.mapStyle' },
          {
            titleKey: 'settings.mapSettings.style.imagery.title',
            descriptionKey: 'settings.mapSettings.style.imagery.description',
          },
        ],
      },
      {
        id: 'layers',
        titleKey: 'settings.mapSettings.layers.title',
        descriptionKey: 'settings.mapSettings.layers.description',
      },
    ],
  },
  {
    pageId: 'integrations',
    to: '/settings/integrations',
    icon: BlocksIcon,
    iconColor: 'amber',
    integrationScope: IntegrationScope.USER,
    permissions: PermissionId.INTEGRATIONS_READ_USER,
    sections: [
      {
        id: 'integrations',
        titleKey: 'settings.integrations.title',
        keywords: ['integration', 'connector', 'account', 'osm', 'dawarich'],
      },
    ],
  },
  {
    pageId: 'system-integrations',
    to: '/settings/system-integrations',
    icon: ServerCogIcon,
    iconColor: 'amber',
    admin: true,
    integrationScope: IntegrationScope.SYSTEM,
    permissions: {
      any: [
        PermissionId.INTEGRATIONS_READ_SYSTEM,
        PermissionId.INTEGRATIONS_WRITE_SYSTEM,
      ],
    },
    sections: [
      {
        id: 'system-integrations',
        titleKey: 'settings.system-integrations.title',
        keywords: ['integration', 'connector', 'service', 'api', 'mapbox'],
      },
    ],
  },
  {
    pageId: 'users',
    to: '/settings/users',
    icon: Contact2Icon,
    iconColor: 'sky',
    admin: true,
    permissions: {
      any: [
        PermissionId.USERS_READ,
        PermissionId.ROLES_READ,
        PermissionId.PERMISSIONS_READ,
      ],
    },
    sections: [
      {
        id: 'users',
        titleKey: 'settings.users.users.title',
        keywords: ['members', 'workspace'],
        to: '/settings/users',
      },
      {
        id: 'roles',
        titleKey: 'settings.users.roles.title',
        to: '/settings/roles',
      },
      {
        id: 'permissions',
        titleKey: 'settings.users.permissions.title',
        to: '/settings/permissions',
      },
    ],
  },
  {
    pageId: 'reports',
    to: '/settings/reports',
    icon: FlagIcon,
    iconColor: 'coral',
    admin: true,
    permissions: PermissionId.MODERATION_MANAGE,
    sections: [
      {
        id: 'reports',
        titleKey: 'settings.reports.title',
        keywords: ['moderation', 'abuse', 'flag', 'review'],
      },
    ],
  },
  // Dev-only entry — surfaces the GPX track simulator for testing
  // location-aware features without physically moving. The whole entry
  // is omitted from the array in production builds, so the page never
  // appears in the nav (route is registered but unreachable from UI).
  ...(import.meta.env.DEV
    ? [
        {
          pageId: 'developer',
          to: '/settings/developer',
          icon: CodeIcon,
          iconColor: 'iris' as const,
          admin: true,
          sections: [
            {
              id: 'gpx-simulator',
              titleKey: 'settings.developer.gpxSimulator.title',
              descriptionKey: 'settings.developer.gpxSimulator.description',
              keywords: ['gpx', 'track', 'simulate', 'replay', 'gps', 'mock'],
            },
            {
              id: 'impersonation',
              titleKey: 'settings.developer.impersonation.title',
              keywords: ['impersonate', 'login as', 'debug user'],
            },
            {
              id: 'building-shading',
              titleKey: 'settings.developer.buildingShading.title',
              descriptionKey: 'settings.developer.buildingShading.description',
              keywords: ['building', 'shadow', 'shading', 'occlusion', 'edge', '3d', 'lighting'],
            },
            {
              id: 'battery-run',
              titleKey: 'settings.developer.batteryRun.title',
              descriptionKey: 'settings.developer.batteryRun.description',
              keywords: ['battery', 'power', 'saver', 'drain', 'gps'],
            },
            {
              id: 'dev-info',
              titleKey: 'settings.developer.info.title',
            },
          ],
        } satisfies SettingsPageDef,
      ]
    : []),
]
