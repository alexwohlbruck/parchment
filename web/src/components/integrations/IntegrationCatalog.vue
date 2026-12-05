<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { computed, onMounted, watch, type Component } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import IntegrationTile from '@/components/integrations/IntegrationTile.vue'
import {
  SearchIcon,
  TriangleAlertIcon,
  ArrowUpDownIcon,
  ArrowUpIcon,
  ArrowDownIcon,
  FilterIcon,
  XIcon,
  DollarSignIcon,
  CloudIcon,
  LinkIcon,
  PuzzleIcon,
  ShieldCheckIcon,
} from 'lucide-vue-next'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { useIntegrationService } from '@/services/integrations/integrations.service'
import { useAppService } from '@/services/app.service'
import { useAuthService } from '@/services/auth/auth.service'
import { canConfigureScope } from '@/lib/integrations/integration-permissions'
import type { IntegrationScope } from '@/types/integrations.types'
import {
  useIntegrationFilters,
  type SortField,
} from '@/composables/integrations/useIntegrationFilters'
import { Input } from '@/components/ui/input'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { SettingsSection } from '@/components/settings'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuTrigger,
  DropdownMenuSub,
  DropdownMenuSubTrigger,
  DropdownMenuSubContent,
  DropdownMenuSeparator,
  DropdownMenuItem,
  DropdownMenuCheckboxItem,
  DropdownMenuLabel,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
} from '@/components/ui/dropdown-menu'
import { Spinner } from '@/components/ui/spinner'

const props = defineProps<{
  scope: IntegrationScope
  sectionId: string
  title: string
}>()

const { t } = useI18n()
const route = useRoute()
const router = useRouter()
const integrationStore = useIntegrationsStore()
const integrationService = useIntegrationService()
const authService = useAuthService()
const { toast } = useAppService()

// Filter + sort state, active-chip derivations, and the sorted/filtered list
// all live in the composable. Bind directly; the template doesn't need to
// know how they're wired.
const {
  searchQuery,
  selectedCapabilities,
  costFilter,
  hostingFilter,
  statusFilter,
  encryptionFilter,
  sortField,
  sortAscending,
  allCapabilities,
  dropdownFilterChips,
  totalFilterCount,
  hasActiveFilters,
  filteredIntegrations,
  toggleFilter,
  removeFilter,
  clearAllFilters,
} = useIntegrationFilters(props.scope)

interface FilterGroup {
  id: string
  icon: Component
  label: string
  selected: string[]
  options: { id: string; label: string }[]
  scrolls?: boolean
}

const filterGroups = computed<FilterGroup[]>(() => {
  const option = (id: string, key: string) => ({ id, label: t(`settings.integrations.filter.${key}`) })
  return [
    {
      id: 'capability',
      icon: PuzzleIcon,
      label: t('settings.integrations.capabilities.title'),
      selected: selectedCapabilities.value,
      options: allCapabilities.value,
      scrolls: true,
    },
    {
      id: 'cost',
      icon: DollarSignIcon,
      label: t('settings.integrations.filter.cost'),
      selected: costFilter.value,
      options: [option('free', 'free'), option('paid', 'paid')],
    },
    {
      id: 'hosting',
      icon: CloudIcon,
      label: t('settings.integrations.filter.hosting'),
      selected: hostingFilter.value,
      options: [option('cloud', 'cloud'), option('selfHosted', 'selfHosted')],
    },
    {
      id: 'status',
      icon: LinkIcon,
      label: t('settings.integrations.filter.status'),
      selected: statusFilter.value,
      options: [option('connected', 'connected'), option('notConnected', 'notConnected')],
    },
    {
      id: 'encryption',
      icon: ShieldCheckIcon,
      label: t('settings.integrations.filter.encryption'),
      selected: encryptionFilter.value,
      options: [option('server', 'serverManaged'), option('e2ee', 'endToEnd')],
    },
  ]
})

const degradedNames = computed(() => [
  ...new Set(
    integrationStore.allIntegrations
      .filter(
        ({ integration, config, scope }) =>
          scope === props.scope &&
          config &&
          integrationStore.isIntegrationDegraded(integration.id),
      )
      .map(({ integration }) => integration.name),
  ),
])

const canConfigure = computed(() =>
  canConfigureScope(props.scope, authService.hasPermission),
)

// Handle OAuth callback query params
function handleOAuthCallback() {
  const osmStatus = route.query.osm as string | undefined
  if (!osmStatus) return

  if (osmStatus === 'connected') {
    toast.success(t('settings.integrations.osm.connected'))
  } else if (osmStatus === 'error') {
    const message = route.query.message as string | undefined
    toast.error(message || t('settings.integrations.osm.authError'))
  }

  router.replace({ query: {} })
}

/**
 * `?integration=<id>` deep-links one tile, from quick edit and settings
 * search. Seeding the search rather than filtering leaves a state the
 * existing clear button can undo.
 */
function focusQueriedIntegration(id: unknown) {
  if (typeof id !== 'string') return

  const match = integrationStore.allIntegrations.find(
    ({ integration, scope }) => integration.id === id && scope === props.scope,
  )
  if (match) searchQuery.value = match.integration.name

  const { integration: _removed, ...rest } = route.query
  router.replace({ query: rest })
}

onMounted(async () => {
  handleOAuthCallback()

  try {
    await integrationService.fetchAvailableIntegrations()
    await integrationService.fetchConfiguredIntegrations()
  } catch (error) {
    console.error('Failed to load integrations:', error)
  }

  watch(() => route.query.integration, focusQueriedIntegration, {
    immediate: true,
  })
})
</script>

<template>
  <div class="flex flex-col gap-4">
    <div
      v-if="
        integrationStore.isLoadingAvailable ||
        integrationStore.isLoadingConfigured
      "
      class="flex justify-center items-center py-10"
    >
      <Spinner class="text-primary" />
    </div>

    <div v-else>
      <SettingsSection
        :id="sectionId"
        :title="title"
        :frame="false"
        :shadow="false"
      >
        <Alert
          v-if="degradedNames.length > 0"
          class="mb-4 border-orange-500/40 bg-orange-500/10 text-orange-900 dark:text-orange-200 [&>svg]:text-orange-600 dark:[&>svg]:text-orange-400"
        >
          <TriangleAlertIcon class="size-4" />
          <AlertTitle>
            {{
              t(
                'settings.integrations.degraded.bannerTitle',
                { names: degradedNames.join(', ') },
                degradedNames.length,
              )
            }}
          </AlertTitle>
          <AlertDescription class="text-orange-800/90 dark:text-orange-200/80">
            {{ t('settings.integrations.degraded.bannerBody', degradedNames.length) }}
          </AlertDescription>
        </Alert>

        <!-- Toolbar -->
        <div class="flex flex-col gap-3">
          <!-- Search, filter, and sort row -->
          <div class="flex items-center gap-2">
            <!-- Search -->
            <div class="relative flex-1">
              <SearchIcon
                class="absolute left-3 top-1/2 -translate-y-1/2 size-4 text-muted-foreground pointer-events-none"
              />
              <Input
                v-model="searchQuery"
                :placeholder="t('settings.integrations.searchPlaceholder')"
                class="pl-9 h-9"
              />
            </div>

            <!-- Filter dropdown -->
            <DropdownMenu>
              <DropdownMenuTrigger as-child>
                <Button
                  variant="outline"
                  size="icon-sm"
                  class="shrink-0 relative size-9"
                  :label="t('settings.integrations.filter.label')"
                >
                  <FilterIcon class="size-4" />
                  <Badge
                    v-if="totalFilterCount > 0"
                    variant="primary"
                    class="absolute -top-1.5 -right-1.5 px-1 py-0 text-[10px] min-w-4 h-4 justify-center"
                  >
                    {{ totalFilterCount }}
                  </Badge>
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" class="w-52">
                <DropdownMenuSub v-for="group in filterGroups" :key="group.id">
                  <DropdownMenuSubTrigger>
                    <component :is="group.icon" class="size-4 mr-2 text-muted-foreground" />
                    {{ group.label }}
                    <Badge
                      v-if="group.selected.length > 0"
                      variant="primary"
                      class="ml-auto px-1.5 py-0 text-[10px] min-w-5 justify-center"
                    >
                      {{ group.selected.length }}
                    </Badge>
                  </DropdownMenuSubTrigger>
                  <DropdownMenuSubContent :class="{ 'max-h-64 overflow-y-auto': group.scrolls }">
                    <DropdownMenuCheckboxItem
                      v-for="option in group.options"
                      :key="option.id"
                      :model-value="group.selected.includes(option.id)"
                      @select.prevent
                      @update:model-value="toggleFilter(group.id, option.id)"
                    >
                      {{ option.label }}
                    </DropdownMenuCheckboxItem>
                  </DropdownMenuSubContent>
                </DropdownMenuSub>

                <!-- Reset -->
                <template v-if="totalFilterCount > 0">
                  <DropdownMenuSeparator />
                  <DropdownMenuItem @select="clearAllFilters">
                    <XIcon class="size-4 mr-2 text-muted-foreground" />
                    {{ t('settings.integrations.filter.reset') }}
                  </DropdownMenuItem>
                </template>
              </DropdownMenuContent>
            </DropdownMenu>

            <!-- Sort dropdown -->
            <DropdownMenu>
              <DropdownMenuTrigger as-child>
                <Button
                  variant="outline"
                  size="icon-sm"
                  class="shrink-0 size-9"
                  :label="t('settings.integrations.sort.label')"
                >
                  <ArrowUpDownIcon class="size-4" />
                </Button>
              </DropdownMenuTrigger>
              <DropdownMenuContent align="end" class="w-48">
                <DropdownMenuLabel
                  class="text-xs text-muted-foreground font-normal"
                >
                  {{ t('settings.integrations.sort.label') }}
                </DropdownMenuLabel>
                <DropdownMenuRadioGroup
                  :model-value="sortField"
                  @update:model-value="(v) => (sortField = v as SortField)"
                >
                  <DropdownMenuRadioItem
                    value="popularity"
                    class="flex items-center justify-between pr-1.5"
                  >
                    <span>{{
                      t('settings.integrations.sort.popularity')
                    }}</span>
                    <button
                      v-if="sortField === 'popularity'"
                      class="p-0.5 rounded hover:bg-muted transition-colors"
                      @click.stop="sortAscending = !sortAscending"
                    >
                      <ArrowUpIcon
                        v-if="sortAscending"
                        class="size-3.5 text-muted-foreground"
                      />
                      <ArrowDownIcon
                        v-else
                        class="size-3.5 text-muted-foreground"
                      />
                    </button>
                  </DropdownMenuRadioItem>
                  <DropdownMenuRadioItem
                    value="alphabetical"
                    class="flex items-center justify-between pr-1.5"
                  >
                    <span>{{
                      t('settings.integrations.sort.alphabetical')
                    }}</span>
                    <button
                      v-if="sortField === 'alphabetical'"
                      class="p-0.5 rounded hover:bg-muted transition-colors"
                      @click.stop="sortAscending = !sortAscending"
                    >
                      <ArrowUpIcon
                        v-if="sortAscending"
                        class="size-3.5 text-muted-foreground"
                      />
                      <ArrowDownIcon
                        v-else
                        class="size-3.5 text-muted-foreground"
                      />
                    </button>
                  </DropdownMenuRadioItem>
                  <DropdownMenuRadioItem
                    value="dateModified"
                    class="flex items-center justify-between pr-1.5"
                  >
                    <span>{{
                      t('settings.integrations.sort.dateModified')
                    }}</span>
                    <button
                      v-if="sortField === 'dateModified'"
                      class="p-0.5 rounded hover:bg-muted transition-colors"
                      @click.stop="sortAscending = !sortAscending"
                    >
                      <ArrowUpIcon
                        v-if="sortAscending"
                        class="size-3.5 text-muted-foreground"
                      />
                      <ArrowDownIcon
                        v-else
                        class="size-3.5 text-muted-foreground"
                      />
                    </button>
                  </DropdownMenuRadioItem>
                </DropdownMenuRadioGroup>
              </DropdownMenuContent>
            </DropdownMenu>
          </div>

          <!-- Capability quick-filter chips -->
          <div class="flex items-center gap-1.5 flex-wrap">
            <button
              v-for="cap in allCapabilities"
              :key="cap.id"
              :class="[
                'rounded-full text-xs h-7 px-2.5 border font-medium transition-colors cursor-pointer',
                selectedCapabilities.includes(cap.id)
                  ? 'bg-primary-100 text-primary-800 border-primary-300 dark:bg-primary-800 dark:text-primary-200 dark:border-primary-600 shadow-xs'
                  : 'bg-transparent text-muted-foreground hover:bg-muted hover:text-foreground',
              ]"
              @click="toggleFilter('capability', cap.id)"
            >
              {{ cap.label }}
            </button>
          </div>

          <!-- Active filter chips (excludes capabilities, shown as toggles above) -->
          <div
            v-if="dropdownFilterChips.length > 0"
            class="flex items-center gap-1.5 flex-wrap"
          >
            <button
              v-for="chip in dropdownFilterChips"
              :key="chip.key"
              class="inline-flex items-center gap-1 rounded-full border bg-background text-foreground px-2.5 py-0.5 text-xs font-medium hover:bg-muted transition-colors"
              @click="removeFilter(chip)"
            >
              {{ chip.label }}
              <XIcon class="size-3" />
            </button>
            <button
              class="text-xs text-muted-foreground hover:text-foreground transition-colors px-1"
              @click="clearAllFilters"
            >
              {{ t('settings.integrations.filter.reset') }}
            </button>
          </div>
        </div>

        <!-- Integration grid -->
        <div
          v-if="filteredIntegrations.length === 0"
          class="text-center py-8 text-muted-foreground"
        >
          {{
            hasActiveFilters
              ? t('settings.integrations.noResults')
              : t('settings.integrations.noAvailable')
          }}
        </div>

        <div
          v-else
          class="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4"
        >
          <IntegrationTile
            v-for="item in filteredIntegrations"
            :key="item.config?.id || `${item.integration.id}:${item.scope}`"
            :integration="item.integration"
            :scope="item.scope"
            :configuration="item.config"
            :disabled="!canConfigure"
          />
        </div>
      </SettingsSection>
    </div>
  </div>
</template>
