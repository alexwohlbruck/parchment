<script setup lang="ts">
import RemoveRecentButton from '@/components/recents/RemoveRecentButton.vue'
import { computed, ref, watch, onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { onClickOutside, useMagicKeys, useDebounceFn } from '@vueuse/core'
import { useAbortController } from '@/composables/useAbortController'
import { useConnectivity } from '@/composables/useConnectivity'
import OfflineDataNotice from '@/components/offline/OfflineDataNotice.vue'
import { useRoute, useRouter } from 'vue-router'
import { useCommandService } from '@/services/command.service'
import { CommandName, useCommandStore } from '@/stores/command.store'
import { useAppStore } from '@/stores/app.store'
import { useRecentsStore } from '@/stores/recents.store'
import { HotkeyId } from '@/stores/hotkey.store'
import { AppRoute } from '@/router'
import {
  ArgumentType,
  CommandArgumentOption,
  PaletteItem,
  type Command as TCommand,
} from '@/types/command.types'
import {
  Command,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '@/components/ui/command'
import {
  SearchIcon,
  MapPinIcon,
  TerminalIcon,
  XIcon,
  SettingsIcon,
  CheckIcon,
} from 'lucide-vue-next'
import { ItemIcon, IconBadgeStack } from '@/components/ui/item-icon'
import RouteBullet from '@/components/transit/bullets/RouteBullet.vue'
import { PlaceCard } from '@/components/place/card'
import { makePlaceDisplay } from '@/services/place/place-display'
import { Badge } from '@/components/ui/badge'
import Kbd from '@/components/ui/kbd/Kbd.vue'
import { fuzzyFilter, noFilter } from '@/lib/utils'
import { useTapToFocus } from '@/composables/sheet/useTapToFocus'
import { TransitionSlide } from '@morev/vue-transitions'
import { useSettingsIndex } from '@/composables/settings/useSettingsIndex'
import { useSettingsScrollTarget } from '@/composables/settings/useSettingsScrollTarget'
import { Spinner } from '@/components/ui/spinner'
import { ASK_OPTION, FULL_SEARCH_OPTION } from '@/services/search-suggestions.service'
import { useAskStore } from '@/stores/ask.store'
import { isAskOffered } from '@/lib/ask/ask-access'
import { groupByCategory } from '@/lib/command/group-by-category'
import { groupByContext } from '@/lib/command/group-by-context'
import { SUGGESTED_COMMAND_LIMIT } from '@/lib/command/command-usage'
import { useCommandUsageStore } from '@/stores/command-usage.store'

const emit = defineEmits<{
  (e: 'inputFocused'): void
  (e: 'update:open', value: boolean): void
  (e: 'update:results', value: boolean): void
}>()

const props = withDefaults(
  defineProps<{
    searchOnOpen?: boolean
    open?: boolean
    showHints?: boolean
    /**
     * Let the results run to their natural length and hand the scrolling to
     * whatever panel the palette sits in — the bottom sheet on mobile, the side
     * panel on desktop — so a long list fills the screen instead of stopping
     * half way down with empty space beneath it. Leave off inside a floating
     * overlay (the ⌘K dialog), where the list has to bound itself.
     */
    fill?: boolean
  }>(),
  {
    searchOnOpen: false,
    open: true,
    showHints: false,
    fill: false,
  },
)

// Inline, not a class: this has to beat CommandList's own `max-h-[50vh]`, and
// which of two competing utility classes wins comes down to stylesheet order.
// Both axes go visible together — CSS promotes a lone `overflow-y: visible`
// back to `auto` when the other axis is clipped, which would quietly leave the
// list a scroller again. Runaway width is caught by the Command root's clip.
const listStyle = computed(() =>
  props.fill ? { maxHeight: 'none', overflow: 'visible' } : undefined,
)

const { t } = useI18n()
const { isOffline } = useConnectivity()
const route = useRoute()
const commandStore = useCommandStore()
const appStore = useAppStore()
const askStore = useAskStore()
const router = useRouter()
const {
  activeCommand,
  activeArgument,
  argumentsList,
  reset: resetCommand,
  executeCommand,
  updateSearchQuery,
} = useCommandService()

const query = ref('')
const commandOpen = computed({
  get: () => props.open ?? true,
  set: value => emit('update:open', value),
})
const showResults = ref(false)
// `open` drops on the press outside, but the results stay up until its click.
watch(showResults, value => emit('update:results', value))
const isDrawerOpen = computed(() => {
  return appStore.obstructingComponentsMap.has('left-sheet')
})

// For async argument options
const argumentOptions = ref<CommandArgumentOption[]>([])
const loadingOptions = ref(false)
let loadingTimer: ReturnType<typeof setTimeout> | null = null
const { nextSignal } = useAbortController()

const container = ref<HTMLElement>()
const commandPalette = ref<InstanceType<typeof Command>>()
const input = ref<InstanceType<typeof CommandInput>>()
useTapToFocus(() => input.value?.inputElement)
const { escape } = useMagicKeys()

const commandUsageStore = useCommandUsageStore()

function filterCommands(commands: TCommand[]) {
  const available = commands.filter(command =>
    commandStore.commandIsAvailable(command),
  )
  return filterFunction.value
    ? filterFunction.value(available, query.value)
    : available
}

const filteredCommands = computed(() => filterCommands(commandStore.commands))

// While typing, only the closest matches are promoted, so a command used often
// can't jump ahead of the one being spelled out.
const suggestedCommands = computed<TCommand[]>(() =>
  commandUsageStore.suggest(
    query.value
      ? filteredCommands.value.slice(0, SUGGESTED_COMMAND_LIMIT)
      : filteredCommands.value,
  ),
)

const commandGroups = computed(() => {
  const suggested = new Set(suggestedCommands.value)
  const byCategory = groupByCategory(
    filteredCommands.value.filter(command => !suggested.has(command)),
    !!query.value,
  )
  return [
    ...groupByContext(filterCommands(commandStore.contextualCommands)).map(
      group => ({ key: `context:${group.context}`, heading: group.context, items: group.items }),
    ),
    ...(suggested.size
      ? [{ key: 'suggested', heading: t('palette.suggested'), items: suggestedCommands.value }]
      : []),
    ...byCategory.map(group => ({
      key: group.category,
      heading: t(`palette.categories.${group.category}`),
      items: group.items,
    })),
  ]
})

// --- Settings entries in the palette ---------------------------------------
// The settings index drives a "Settings" group in the palette so users can
// jump straight to a section by name (e.g. "3D terrain"). A single shared
// limit keeps the palette from being dominated by settings results when
// the query is broad.
const SETTINGS_PALETTE_RESULT_LIMIT = 8
const { search: searchSettings } = useSettingsIndex()
const { navigateToSection } = useSettingsScrollTarget()
const filteredSettings = computed(() => {
  return searchSettings(query.value, SETTINGS_PALETTE_RESULT_LIMIT)
})

function onSettingSelected(entry: { to: string; sectionId: string }) {
  navigateToSection(entry.to, entry.sectionId)
  closePalette()
}

const filteredArgumentOptions = computed(() => {
  return filterFunction.value
    ? filterFunction.value(argumentOptions.value, query.value)
    : argumentOptions.value
})

const SEARCH_GROUP_ORDER = [
  'browse',
  'ask',
  'frequents',
  'suggestedCategories',
  'recents',
  'brands',
  'categories',
  'places',
  'askLast',
] as const

/**
 * A palette option rendered as a place. Tile groups (Frequents) are saved
 * places, so they get the same card the rest of the app uses; the option
 * carries no route because selecting one hands the value back to the palette
 * rather than navigating.
 */
function optionDisplay(option: CommandArgumentOption) {
  return makePlaceDisplay({
    title: option.name,
    icon: option.iconName ?? 'MapPin',
    iconPack: option.iconPack ?? 'lucide',
    color: option.color,
    customColor: option.iconColor,
    imageUrl: option.imageUrl ?? null,
    address: option.description ?? null,
  })
}

/**
 * Deal chip items into two rows, alternating, so the row order matches the
 * column-major fill this layout used to get from the grid — the leading items
 * stay leading across both rows rather than the second row starting halfway
 * down the list.
 */
function chipRows(items: CommandArgumentOption[]): CommandArgumentOption[][] {
  if (items.length <= 2) return [items]
  const rows: CommandArgumentOption[][] = [[], []]
  items.forEach((item, i) => rows[i % 2].push(item))
  return rows
}

// Layout per group. Most groups render as a vertical list; Frequents renders as
// a horizontal row of tile cards, and the common-categories browse shortcuts as
// a two-column grid of chips. Extend this map to add more.
const GROUP_LAYOUT: Record<string, 'list' | 'tiles' | 'chips'> = {
  frequents: 'tiles',
  // Category results are browse shortcuts whether they were suggested for an
  // empty query or matched against a typed one, so both render as chips —
  // several fit in the space one list row would take, and they read as
  // "narrow the search" rather than "here is a result".
  suggestedCategories: 'chips',
  categories: 'chips',
}

const groupedArgumentOptions = computed(() => {
  if (!isSearch.value) return null

  const groups: {
    key: string
    heading: string
    layout: 'list' | 'tiles' | 'chips'
    items: CommandArgumentOption[]
  }[] = []
  for (const groupKey of SEARCH_GROUP_ORDER) {
    const items = filteredArgumentOptions.value.filter(
      item => item.group === groupKey,
    )
    if (items.length > 0) {
      groups.push({
        key: groupKey,
        heading: t(`palette.commands.search.groups.${groupKey}`),
        layout: GROUP_LAYOUT[groupKey] ?? 'list',
        items,
      })
    }
  }
  return groups
})

function openPalette(withSearch = false) {
  commandOpen.value = true
  showResults.value = true
  focusInput()

  if (withSearch) {
    openSearchCommand()
  }
}

function openSearchCommand() {
  const searchCommand = commandStore.commands.find(
    command => command.id === 'search',
  )
  executeCommand(searchCommand!)
}

function closePalette() {
  clearInput()
  blurInput()
  showResults.value = false
}

function closeDrawer() {
  router.push({ name: AppRoute.MAP })
}

function resetOrClose() {
  if (query.value) {
    clearInput()
  } else if (activeArgument.value) {
    resetCommand()
  } else if (showResults.value) {
    closePalette()
  } else if (isDrawerOpen.value) {
    closeDrawer()
  }
}

function focusInput() {
  input.value?.inputElement?.focus()
}

function blurInput() {
  input.value?.inputElement?.blur()
  commandOpen.value = false
}

function clearInput() {
  query.value = ''
}

function resetPalette() {
  closePalette()
  resetCommand()
}

// Expose functions for parent components
defineExpose({
  openPalette,
  closePalette,
  resetPalette,
  focusInput,
  blurInput,
  clearInput,
  openSearchCommand,
})

function inputFocused(event: FocusEvent) {
  emit('inputFocused')
  if (!showResults.value) {
    openPalette(props.searchOnOpen)
  }
}

// TODO: Come up with better method
// TODO: Fix type error
onClickOutside(container as any, event => {
  closePalette()
  resetCommand()
})

function onTab(event: KeyboardEvent) {
  if (!isSearch.value || !query.value.trim()) return
  const access = askStore.access
  if (!isAskOffered(access)) return
  event.preventDefault()
  onArgumentSelected(ASK_OPTION)
}

// Enter runs the full search until a row is picked with the arrow keys, so it
// never waits on suggestions or lands on whichever row happened to load first.
const rowPicked = ref(false)
const enterSearches = computed(() => isSearch.value && !!query.value.trim() && !rowPicked.value)

function onKeydownCapture(event: KeyboardEvent) {
  if (!enterSearches.value || event.target !== input.value?.inputElement) return
  if (event.key === 'Enter' && !event.isComposing) {
    event.preventDefault()
    event.stopPropagation()
    onArgumentSelected(FULL_SEARCH_OPTION)
  } else if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    rowPicked.value = true
    if (event.key === 'ArrowDown') {
      event.preventDefault()
      event.stopPropagation()
      commandPalette.value?.highlightFirstItem()
    }
  }
}

function onBackspace() {
  if (query.value === '') {
    resetCommand()
    openPalette()
  }
}

async function onCommandSelected(command: TCommand) {
  await executeCommand(command)
  if (command.arguments) {
    clearInput()
  } else {
    closePalette()
  }
}

async function onArgumentSelected(value: ArgumentType) {
  if (activeCommand.value) {
    await executeCommand(activeCommand.value, value)
  }

  // If we have no more arguments left, close the palette
  // TODO: This logic is done already in command service, reuse it
  const totalArgs = activeCommand.value?.arguments?.length || 0
  const argsLeft = argumentsList.value.length
  if (totalArgs - argsLeft === 0) {
    closePalette()
  }
}

// Load argument options with async support
async function loadArgumentOptions(signal?: AbortSignal) {
  if (!activeArgument.value) return

  if (loadingTimer) clearTimeout(loadingTimer)
  loadingTimer = setTimeout(() => { loadingOptions.value = true }, 400)
  try {
    const items = activeArgument.value.getItems(undefined, signal)
    if (items instanceof Promise) {
      const resolved = await items
      // A superseded request doesn't reject here: the search service turns an
      // axios cancel into an empty array. Assigning it would blank the list the
      // newer request is about to fill, which reads as a flicker while typing.
      if (signal?.aborted) return
      argumentOptions.value = resolved
    } else {
      argumentOptions.value = items
    }
  } catch (error) {
    if (error instanceof DOMException && error.name === 'AbortError') return
    console.error('Error loading argument options:', error)
    argumentOptions.value = []
  } finally {
    // Same reasoning: a superseded request must not clear the spinner that the
    // request which replaced it is still waiting on.
    if (!signal?.aborted) {
      if (loadingTimer) clearTimeout(loadingTimer)
      loadingOptions.value = false
    }
  }
}

// The idle search state renders before recents have been fetched and decrypted
// (see the empty-query branch in command.store), so the list is rebuilt once
// they arrive. Only while the input is empty: with a query typed, the options
// come from a server search that shouldn't be re-issued for this.
const recentsStore = useRecentsStore()
watch(
  () => [recentsStore.searches, recentsStore.places],
  () => {
    if (isSearch.value && !query.value && activeArgument.value) {
      loadArgumentOptions()
    }
  },
)

// Watch for command/argument changes to load options
watch(activeArgument, async newArg => {
  if (newArg) {
    await loadArgumentOptions()
  } else {
    argumentOptions.value = []
  }
})

// Create a debounced function for loading search options.
// nextSignal() cancels the previous in-flight autocomplete request before issuing a new one.
//
// 150ms: barrelman's autocomplete now answers in ~20-40ms server-side (it was
// 0.5-1.5s, with short prefixes reaching 10-20s), so the debounce no longer has
// to hide backend latency — it only has to avoid firing on every keystroke of a
// fast typist. Superseded requests are aborted above, so the extra in-flight
// requests a shorter window allows are cancelled rather than raced.
const debouncedLoadOptions = useDebounceFn(async () => {
  // Load options if we're in search mode
  if (activeCommand.value?.id === CommandName.SEARCH && activeArgument.value) {
    await loadArgumentOptions(nextSignal())
  }
}, 150)

// Watch query and handle search
watch(query, newQuery => {
  rowPicked.value = false
  // First update the search query in the command service immediately
  updateSearchQuery(newQuery)

  // Then trigger debounced loading of search options
  debouncedLoadOptions()
})

// Load argument options on open if command is selected and requires arguments
watch(
  () => props.open,
  async isOpen => {
    if (isOpen && activeArgument.value) await loadArgumentOptions()
  },
  { immediate: true },
)

watch(escape, value => {
  if (value) {
    resetCommand()
    closePalette()
  }
})

const placeholder = computed(() => {
  return showResults.value
    ? activeCommand.value
      ? t('palette.placeholder.argument')
      : t('palette.placeholder.command')
    : t('palette.placeholder.default')
})

const icon = computed(() => {
  return showResults.value
    ? (activeCommand.value?.icon ?? TerminalIcon)
    : SearchIcon
})

const selectedValue = computed(() => activeArgument.value?.selected?.())

const isSearch = computed(() => {
  return activeCommand.value?.id === CommandName.SEARCH
})

const filterFunction = computed(() => {
  if (isSearch.value) {
    // Don't filter for autocomplete search, backend will handle this
    return noFilter
  } else {
    // Use fuzzy search for commands with name, description, and keywords as searchable fields
    return (items: any[], query: string) =>
      fuzzyFilter(items, query, {
        keys: ['name', 'description', 'keywords'],
        preserveOrder: false, // Sort by relevance for better command search results
      })
  }
})
</script>

<template>
  <div ref="container" @keydown.capture="onKeydownCapture">
    <Command
      class="border bg-background/85 backdrop-blur-xl backdrop-saturate-150"
      ref="commandPalette"
      v-model:open="commandOpen"
      :ignore-filter="true"
    >
      <CommandInput
        ref="input"
        v-model="query"
        :placeholder="placeholder"
        @focus="inputFocused($event)"
        @keydown.backspace="onBackspace()"
        @keydown.tab="onTab"
        :enterkeyhint="isSearch ? 'search' : undefined"
      >
        <template v-slot:prefix>
          <component :is="icon" class="size-4! shrink-0 opacity-50" />

          <template v-if="activeCommand">
            <div
              class="select-none whitespace-nowrap rounded-md bg-primary-tinted border px-1.5 py-1 font-sans text-xs"
            >
              {{ activeCommand.name }}
            </div>
          </template>
        </template>
        <template v-slot:postfix>
          <div class="relative w-24 h-6 flex items-center justify-end">
            <transition-slide :duration="200" :offset="['100%', 0]">
              <div
                v-if="!showResults"
                class="absolute flex gap-1 transition-all duration-200"
                :class="showResults || isDrawerOpen ? 'right-6' : 'right-0'"
              >
                <Kbd :hotkey="['mod', 'k']" size="xs" />
              </div>
            </transition-slide>
            <transition-slide :duration="200" :offset="['100%', 0]">
              <div
                v-if="showResults || isDrawerOpen"
                class="absolute right-0 w-4"
              >
                <XIcon
                  class="size-4! cursor-pointer opacity-50 hover:opacity-100"
                  @click="resetOrClose()"
                />
              </div>
            </transition-slide>
          </div>
        </template>
      </CommandInput>

      <template v-if="showResults">
        <!-- Top-level commands list -->
        <CommandList v-if="!activeArgument" :style="listStyle">
          <CommandGroup
            v-for="group in commandGroups"
            :key="group.key"
            :heading="group.heading"
          >
            <CommandItem
              v-for="command in group.items"
              :key="`${group.key}:${command.id}`"
              :value="command"
              class="flex gap-2"
              @select="onCommandSelected(command)"
            >
              <component :is="command.icon" class="size-5" />
              <div class="flex-1 flex flex-col">
                <span class="font-semibold">
                  {{ command.name
                  }}<template v-if="command.arguments">...</template>
                </span>
                <span class="text-sm text-muted-foreground" v-if="command.description">
                  {{ command.description }}
                </span>
              </div>
              <Kbd
                v-if="command.hotkey"
                :hotkey="command.hotkey"
                class="ml-2"
              ></Kbd>
            </CommandItem>
          </CommandGroup>

          <!-- Settings entries: only shown while the user is typing, so the
               idle palette stays focused on top-level commands. -->
          <CommandGroup
            v-if="query.length && filteredSettings.length"
            :heading="t('settings.title')"
          >
            <CommandItem
              v-for="entry in filteredSettings"
              :key="`settings-${entry.pageId}-${entry.sectionId}-${entry.title}`"
              :value="entry"
              class="flex gap-2"
              @select="onSettingSelected(entry)"
            >
              <SettingsIcon class="size-5" />
              <div class="flex-1 flex flex-col">
                <span class="font-semibold">{{ entry.title }}</span>
                <span class="text-sm text-muted-foreground">
                  {{ entry.pageTitle
                  }}<template v-if="entry.level === 'item'">
                    · {{ entry.sectionTitle }}</template>
                </span>
              </div>
            </CommandItem>
          </CommandGroup>

          <!-- TODO: i18n -->
          <CommandEmpty>{{ t('palette.noResults') }}</CommandEmpty>
        </CommandList>

        <!-- Command selected, display arguments. For search we also render with
             no query typed so the empty state can show recents + shortcuts. -->
        <CommandList
          v-if="activeArgument && (!isSearch || query.length || (groupedArgumentOptions && groupedArgumentOptions.length > 0))"
          :style="listStyle"
          :class="{ '[&_[data-highlighted]:not(:hover)]:bg-transparent': enterSearches }"
        >
          <div v-if="loadingOptions" class="py-6 text-center">
            <Spinner size="icon" class="mx-auto opacity-50" />
            <p class="mt-2 text-sm text-muted-foreground">
              Loading suggestions...
            </p>
          </div>

          <!-- Grouped rendering for search command -->
          <template v-else-if="groupedArgumentOptions">
            <OfflineDataNotice
              v-if="isOffline && query.length && groupedArgumentOptions.length"
              :text="t('offlineMaps.notice.search')"
              class="mx-2 mt-2"
            />
            <CommandEmpty v-if="groupedArgumentOptions.length === 0">
              No results found.
            </CommandEmpty>
            <CommandGroup
              v-for="group in groupedArgumentOptions"
              :key="group.key"
              :heading="group.heading"
            >
              <!-- Tile layout: horizontal scrolling cards (e.g. Frequents). -->
              <div
                v-if="group.layout === 'tiles'"
                class="flex items-stretch gap-2 overflow-x-auto scrollbar-hidden px-1 pb-1"
              >
                <!-- Selecting hands the value back to the palette rather than
                     navigating, so the card acts as a button. -->
                <PlaceCard
                  v-for="argumentOption in group.items"
                  :key="argumentOption.value"
                  :display="optionDisplay(argumentOption)"
                  variant="tile"
                  size="xs"
                  icon-variant="ghost"
                  :navigate="false"
                  as="button"
                  class="w-40 hover:bg-secondary/40"
                  @click="onArgumentSelected(argumentOption.value)"
                />
              </div>

              <!-- Chip layout: two-row, horizontally scrolling browse shortcuts (Categories).
                   Two independent flex rows rather than a grid: a grid sizes each
                   column to its widest cell and stretches the other to match, so
                   "Coffee" was padded out to "Restaurants" width. Rows here scroll
                   together but size each chip to its own label. -->
              <div
                v-else-if="group.layout === 'chips'"
                class="overflow-x-auto scrollbar-hidden px-1 pb-1"
              >
                <div class="w-max flex flex-col gap-2">
                  <div
                    v-for="(row, rowIndex) in chipRows(group.items)"
                    :key="rowIndex"
                    class="flex items-center gap-2"
                  >
                    <button
                      v-for="argumentOption in row"
                      :key="argumentOption.value"
                      type="button"
                      class="shrink-0 flex items-center gap-1.5 rounded-full border bg-card depth hover:bg-secondary/40 transition-colors pl-1 pr-2.5 py-1 text-left"
                      @click="onArgumentSelected(argumentOption.value)"
                    >
                      <ItemIcon
                        :icon="argumentOption.iconName"
                        :icon-pack="argumentOption.iconPack"
                        :custom-color="argumentOption.iconColor"
                        shape="circle"
                        variant="solid"
                        size="xs"
                      />
                      <span class="text-sm font-medium whitespace-nowrap">{{ argumentOption.name }}</span>
                    </button>
                  </div>
                </div>
              </div>

              <!-- Default list layout. -->
              <CommandItem
                v-for="argumentOption in group.layout === 'list' ? group.items : []"
                :key="argumentOption.value"
                :value="argumentOption"
                class="flex gap-2"
                @select="onArgumentSelected(argumentOption.value)"
              >
                <!-- A transit line wears its own bullet. Centered in the icon
                     column; a wordy short name widens into a pill, exactly as
                     it does on departure boards. -->
                <span
                  v-if="argumentOption.bullet"
                  class="flex items-center justify-center min-w-8 shrink-0"
                >
                  <RouteBullet
                    :label="argumentOption.bullet.label"
                    :color="argumentOption.bullet.color"
                    :text-color="argumentOption.bullet.textColor"
                    size="md"
                  />
                </span>
                <span
                  v-else-if="argumentOption.iconName || argumentOption.iconColor || argumentOption.imageUrl"
                  class="relative shrink-0"
                >
                  <ItemIcon
                    :icon="argumentOption.iconName"
                    :icon-pack="argumentOption.iconPack"
                    :color="argumentOption.color"
                    :custom-color="argumentOption.iconColor"
                    :image-url="argumentOption.imageUrl"
                    shape="circle"
                    variant="solid"
                    size="sm"
                  />
                  <IconBadgeStack
                    v-if="argumentOption.badges?.length"
                    :badges="argumentOption.badges"
                  />
                </span>
                <component
                  v-else-if="argumentOption.icon"
                  :is="argumentOption.icon"
                  class="size-5 opacity-50"
                />
                <div class="flex-1 flex flex-col">
                  <span class="font-semibold">{{ argumentOption.name }}</span>
                  <span
                    class="text-sm text-muted-foreground"
                    v-if="argumentOption.description"
                  >
                    {{ argumentOption.description }}
                  </span>
                </div>
                <RemoveRecentButton
                  v-if="argumentOption.recentId"
                  :identity="argumentOption.recentId"
                  class="-my-1 -mr-1"
                  @removed="argumentOptions = argumentOptions.filter(o => o.recentId !== argumentOption.recentId)"
                />
              </CommandItem>
            </CommandGroup>
          </template>

          <!-- Default flat rendering for non-search commands -->
          <CommandGroup v-else :heading="activeArgument.name">
            <CommandEmpty v-if="argumentOptions.length === 0">
              No results found.
            </CommandEmpty>
            <CommandItem
              v-for="argumentOption in filteredArgumentOptions"
              :key="argumentOption.value"
              :value="argumentOption"
              class="flex gap-2"
              :aria-current="argumentOption.value === selectedValue || undefined"
              @select="onArgumentSelected(argumentOption.value)"
            >
              <component
                v-if="activeArgument.customItemComponent"
                :is="activeArgument.customItemComponent"
                v-bind:argumentOption="argumentOption"
              />

              <template v-else>
                <ItemIcon
                  v-if="argumentOption.iconColor"
                  :icon="argumentOption.iconName"
                  :icon-pack="argumentOption.iconPack"
                  :custom-color="argumentOption.iconColor"
                  shape="circle"
                  variant="solid"
                  size="sm"
                />
                <component
                  v-else-if="argumentOption.icon"
                  :is="argumentOption.icon"
                  class="size-5 opacity-50"
                />
                <div class="flex-1 flex flex-col">
                  <span class="flex items-center gap-2 font-semibold">
                    {{ argumentOption.name }}
                    <Badge
                      v-if="argumentOption.premium"
                      variant="primary"
                      class="text-[10px] px-1.5 py-0"
                    >
                      Premium
                    </Badge>
                  </span>
                  <span
                    class="text-sm text-muted-foreground"
                    v-if="argumentOption.description"
                  >
                    {{ argumentOption.description }}
                  </span>
                </div>
              </template>
              <CheckIcon
                v-if="argumentOption.value === selectedValue"
                class="size-4 shrink-0 text-primary"
              />
            </CommandItem>
          </CommandGroup>

        </CommandList>
      </template>

      <!-- Keyboard shortcut hints -->
      <div
        v-if="showHints"
        class="flex items-center gap-4 px-3 py-2 text-xs text-muted-foreground bg-muted/50 border-t"
      >
        <div class="flex items-center gap-1.5">
          <Kbd :hotkeyId="HotkeyId.COMMAND_PALETTE" size="xs" />
          <span>{{ t('palette.footer.openPalette') }}</span>
        </div>
        <div class="flex items-center gap-1.5">
          <div class="flex items-center gap-0.5">
            <Kbd :hotkey="['up']" size="xs" />
            <Kbd :hotkey="['down']" size="xs" />
          </div>
          <span>{{ t('palette.footer.moveUpDown') }}</span>
        </div>
        <div class="flex items-center gap-1.5">
          <Kbd :hotkey="['enter']" size="xs" />
          <span>{{ t('palette.footer.open') }}</span>
        </div>
        <div class="flex items-center gap-1.5">
          <Kbd :hotkey="['escape']" size="xs" />
          <span>{{ t('palette.footer.close') }}</span>
        </div>
      </div>
    </Command>
  </div>
</template>
