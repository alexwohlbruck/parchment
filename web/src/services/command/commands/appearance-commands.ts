import { Command } from '@/types/command.types'
import {
  DraftingCompassIcon,
  PaintbrushIcon,
  PaletteIcon,
  SunMoonIcon,
} from 'lucide-vue-next'
import {
  allRadii,
  uiThemes,
  type UiTheme,
} from '@/stores/theme.store'
import { ACCENT_COLORS, type AccentColor } from '@/lib/theme/themes'

import { CommandName } from '@/lib/command/command-name'
import type { CommandContext } from './command-context'

export function appearanceCommands(context: CommandContext): Command[] {
  const { t, themeStore } = context

  const { setAccentColor, setRadius, setUiTheme, toggleDark } = themeStore

  return [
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
          itemKind: 'color',
          getItems() {
            // TODO: This get called for each item, should be called once
            return ACCENT_COLORS.map(color => ({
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
  ]
}
