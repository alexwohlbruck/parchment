import { Command } from '@/types/command.types'
import { Locale } from '@/lib/i18n'
import { LanguagesIcon, RulerIcon, LeafIcon } from 'lucide-vue-next'
import { POWER_SAVERS } from '@/lib/power/power-saver'
import type { PowerSaver } from '@/types/power.types'

import { UnitSystem } from '@/types/map.types'

import { CommandName } from '@/lib/command/command-name'
import type { CommandContext } from './command-context'

export function preferenceCommands(context: CommandContext): Command[] {
  const { t, locale, power, unitSystem } = context

  return [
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
  ]
}
