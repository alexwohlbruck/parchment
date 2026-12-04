import { defineStore, storeToRefs } from 'pinia'
import { computed, shallowRef } from 'vue'
import { useRouter } from 'vue-router'
import { Command, CommandArgumentOption } from '@/types/command.types'
import { useThemeStore } from '@/stores/theme.store'
import { useMapStore } from '@/stores/map/map.store'
import { useMapStylesStore } from '@/stores/map-style/map-styles.store'
import { usePowerStore } from '@/stores/power.store'
import { useAppStore } from '@/stores/app.store'
import { useMapService } from '@/services/map/map.service'

import { useI18n } from 'vue-i18n'
import { useAuthService } from '@/services/auth/auth.service'
import { useSearchService } from '@/services/search/search.service'

import { CommandName } from '@/lib/command/command-name'

import type { CommandContext } from '@/services/command/commands/command-context'
import { searchCommands } from '@/services/command/commands/search-commands'
import { navigationCommands } from '@/services/command/commands/navigation-commands'
import { appearanceCommands } from '@/services/command/commands/appearance-commands'
import { mapCommands } from '@/services/command/commands/map-commands'
import { preferenceCommands } from '@/services/command/commands/preference-commands'
import { COMMAND_ORDER } from '@/lib/command/command-order'

export const useCommandStore = defineStore('command', () => {
  const router = useRouter()
  const themeStore = useThemeStore()
  const power = usePowerStore()
  const authService = useAuthService()
  const mapService = useMapService()

  const { t, locale } = useI18n()
  const placeSearchService = useSearchService()

  const mapStore = useMapStore()
  const { settings, controlSettings } = storeToRefs(mapStore)
  const { unitSystem } = storeToRefs(useAppStore())

  const context: CommandContext = {
    router,
    t,
    locale,
    themeStore,
    power,
    authService,
    mapService,
    mapStore,
    mapStylesStore: useMapStylesStore(),
    settings,
    controlSettings,
    unitSystem,
    placeSearchService,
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
    const built = new Map(
      [
        ...searchCommands(context),
        ...navigationCommands(context),
        ...appearanceCommands(context),
        ...mapCommands(context),
        ...preferenceCommands(context),
      ].map(command => [command.id, command]),
    )
    return COMMAND_ORDER.map(id => built.get(id)!)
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
