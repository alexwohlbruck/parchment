<script setup lang="ts">
import type { LngLat } from '@/types/map.types'
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { SearchIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Chip } from '@/components/ui/chip'
import { ItemIcon } from '@/components/ui/item-icon'
import { Input } from '@/components/ui/input'
import { useAheadSearch } from '@/composables/guidance/useAheadSearch'
import { useResultMarkers } from '@/composables/guidance/useResultMarkers'
import PickNumber from './PickNumber.vue'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { bannerDistance } from '@/lib/guidance/guidance-display'
import { formatDurationCompact } from '@/lib/time-format'
import {
  getSearchResultCategory,
  getSearchResultName,
} from '@/lib/search/search-result'
import { toast } from '@/lib/toast'
import { getCategoryColor } from '@/services/place/place-colors'
import { useThemeStore } from '@/stores/theme.store'
import type { AheadResult } from '@/services/guidance/route-search.service'
import type { AlongRouteCategory } from '@server/types/route-search.types'

const props = defineProps<{ metric: boolean }>()
const emit = defineEmits<{ done: []; found: [places: LngLat[]] }>()
const { t } = useI18n()
const guidance = useGuidanceStore()
const theme = useThemeStore()
const { categories, results, loading, failed, search } = useAheadSearch()

const free = computed(() => guidance.kind === 'free')
const active = ref<string | null>(null)
const query = ref('')
const searched = ref(false)
const adding = ref<string | null>(null)

async function run(params: { query?: string; categories?: string[] }) {
  searched.value = true
  await search(params)
  if (results.value.length) emit('found', results.value.map(r => r.place.geometry.value.center))
}

function pick(category: AlongRouteCategory) {
  active.value = category.id
  query.value = ''
  void run({ categories: [category.id] })
}

function submit() {
  if (!query.value.trim()) return
  active.value = null
  void run({ query: query.value.trim() })
}

function distance(meters: number) {
  const { value, unit } = bannerDistance(meters, props.metric)
  return t('guidance.ahead.ahead', { distance: `${value} ${t(`guidance.units.${unit}`)}` })
}

function detour(result: AheadResult) {
  if (result.detourSeconds == null) return null
  return result.detourSeconds < 60
    ? t('guidance.ahead.onTheWay')
    : t('guidance.ahead.detour', { duration: formatDurationCompact(result.detourSeconds) })
}

async function add(result: AheadResult | undefined) {
  if (!result || adding.value) return
  adding.value = result.place.id
  const stop = { label: getSearchResultName(result.place), location: result.place.geometry.value.center }
  const added = free.value ? await guidance.headTo({ ...stop, placeId: result.place.id }) : await guidance.addStop(stop)
  adding.value = null
  if (added) emit('done')
  else toast.error(t(free.value ? 'guidance.free.goFailed' : 'guidance.ahead.addFailed'))
}

useResultMarkers(
  () => results.value.map(r => ({ location: r.place.geometry.value.center, name: getSearchResultName(r.place), category: getSearchResultCategory(r.place) })),
  i => void add(results.value[i]),
)
</script>

<template>
  <div class="space-y-3">

    <form class="relative" @submit.prevent="submit">
      <SearchIcon class="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-muted-foreground" />
      <Input
        v-model="query"
        class="h-11 rounded-full pl-9"
        :placeholder="t(free ? 'guidance.free.ahead.placeholder' : 'guidance.ahead.placeholder')"
        enterkeyhint="search"
      />
    </form>

    <div class="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
      <Chip
        v-for="category in categories"
        :key="category.id"
        variant="toggle"
        :label="category.shortName"
        :model-value="active === category.id"
        class="h-10 shrink-0 pl-1 pr-4 text-sm"
        @update:model-value="pick(category)"
      >
        <template #leading>
          <ItemIcon
            :icon="category.iconName || 'MapPin'"
            :icon-pack="category.iconPack"
            :custom-color="getCategoryColor(category.iconCategory || 'default', theme.isDark)"
            size="sm"
            shape="circle"
            variant="solid"
          />
        </template>
      </Chip>
    </div>

    <div v-if="loading" class="py-6 text-center text-sm text-muted-foreground">…</div>
    <div v-else-if="failed" class="py-6 text-center text-sm text-muted-foreground">{{ t('guidance.ahead.failed') }}</div>
    <div v-else-if="searched && !results.length" class="py-6 text-center text-sm text-muted-foreground">
      {{ t(free ? 'guidance.free.ahead.empty' : 'guidance.ahead.empty') }}
    </div>
    <ol v-else class="divide-y">
      <li v-for="(result, i) in results" :key="result.place.id" class="flex items-center gap-3 py-3">
        <PickNumber :n="i + 1" :category="getSearchResultCategory(result.place)" />
        <div class="min-w-0 flex-1">
          <div class="truncate text-sm font-medium">{{ getSearchResultName(result.place) }}</div>
          <div class="text-xs text-muted-foreground tabular-nums">
            {{ distance(result.alongDistance) }}<template v-if="detour(result)"> · {{ detour(result) }}</template>
          </div>
        </div>
        <Button variant="secondary" class="h-10 shrink-0 rounded-full px-4" :disabled="adding != null" @click="add(result)">
          {{ t(free ? 'guidance.free.go' : 'guidance.ahead.add') }}
        </Button>
      </li>
    </ol>
  </div>
</template>
