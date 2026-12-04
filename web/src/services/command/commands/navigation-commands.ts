import { Command } from '@/types/command.types'
import type { Icon } from '@/types/app.types'
import {
  ChevronsRightIcon,
  CornerUpRightIcon,
  FrameIcon,
  BookmarkIcon,
  HelpCircleIcon,
  HistoryIcon,
  LayersIcon,
  LayoutDashboardIcon,
  LibraryIcon,
  LogOutIcon,
  MapIcon,
  RouteIcon,
  SettingsIcon,
  TelescopeIcon,
  MessageCircleQuestionIcon,
} from 'lucide-vue-next'

import { appEventBus } from '@/lib/event-bus'

import { AppRoute } from '@/router/app-route'
import { useAskStore } from '@/stores/ask.store'
import { isAskOffered } from '@/lib/ask/ask-access'
import { CommandName } from '@/lib/command/command-name'
import type { CommandContext } from './command-context'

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

export function navigationCommands(context: CommandContext): Command[] {
  const { router, t, authService } = context

  return [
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
      id: CommandName.SIGN_OUT,
      name: t('palette.commands.signOut.name'),
      description: t('palette.commands.signOut.description'),
      keywords: t('palette.commands.signOut.keywords'),
      icon: LogOutIcon,
      action: authService.confirmAndSignOut,
    },
  ]
}
