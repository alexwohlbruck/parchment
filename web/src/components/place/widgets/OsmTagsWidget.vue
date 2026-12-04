<script setup lang="ts">
import { safeHref } from '@/lib/safe-href'
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import type { WidgetResponse, WidgetDescriptor, Place } from '@/types/place.types'
import PlaceSection from '@/components/place/details/PlaceSection.vue'
import { formatWord } from '@/lib/string'
import { getOsmTagLabel, osmKeyToI18nKey } from '@/lib/place/osm-tag-labels'
import {
  DATE_KEYS,
  LENGTH_KEYS,
  METRES_RE,
  formatOsmDate,
  groupOsmTags,
  type TagGroup,
} from '@/lib/place/osm-tag-display'
import { useAppStore } from '@/stores/app.store'
import { useClipboard } from '@/composables/useClipboard'
import { useUnits } from '@/composables/useUnits'
import { FloorNumbering } from '@/types/map.types'

const props = defineProps<{
  data: WidgetResponse<Record<string, string>>
  descriptor: WidgetDescriptor
  place: Partial<Place>
}>()

const { t } = useI18n()
const appStore = useAppStore()
const { copy } = useClipboard()
const { formatElevation } = useUnits()

/** Translate an OSM tag key label, falling back to the English TAG_LABELS dict. */
function tagLabel(key: string): string {
  const i18nKey = `place.osmTags.labels.${osmKeyToI18nKey(key)}`
  return t(i18nKey, getOsmTagLabel(key))
}

function formatValue(key: string, value: string): { text: string; href?: string } {
  const href = safeHref(value)
  if (href) return { text: value, href }

  // Floor/level display — adjust for one-based numbering
  if (key === 'level') {
    const num = parseInt(value, 10)
    if (!isNaN(num) && appStore.floorNumbering === FloorNumbering.ONE_BASED) {
      return { text: String(num + 1) }
    }
  }

  if (LENGTH_KEYS.has(key)) {
    const metres = METRES_RE.exec(value.trim())
    if (metres) return { text: formatElevation(Number(metres[1])) }
  }

  // Date fields
  if (DATE_KEYS.has(key)) {
    const formatted = formatOsmDate(value)
    if (formatted) return { text: formatted }
  }

  // Semicolon-separated lists (e.g. cuisine=italian;pizza)
  if (value.includes(';')) {
    return { text: value.split(';').map(v => formatWord(v.trim())).filter(Boolean).join(', ') }
  }

  // Speed limit — append units if raw number
  if (key === 'maxspeed' && /^\d+$/.test(value)) return { text: t('place.osmTags.speedLimit', { value }) }

  // Canonical yes/no
  if (value === 'yes') return { text: t('general.yes') }
  if (value === 'no') return { text: t('general.no') }
  if (value === 'only') return { text: t('place.osmTags.values.only') }
  if (value === 'limited') return { text: t('place.osmTags.values.limited') }
  if (value === 'designated') return { text: t('place.osmTags.values.designated') }
  if (value === 'permissive') return { text: t('place.osmTags.values.permissive') }

  return { text: formatWord(value) }
}

interface TagValueRow {
  id: string
  label: string
  text: string
  rawValue: string
  href?: string
  nested: boolean
}

interface TagGroupDisplay {
  id: string
  caption?: string
  rows: TagValueRow[]
}

const tags = computed(() => props.data.data.value as Record<string, string>)

const groupedTags = computed(() => groupOsmTags(tags.value))

function valueRow(key: string, label: string, value: string, nested = false): TagValueRow {
  return { id: key, label, rawValue: value, nested, ...formatValue(key, value) }
}

function knownLabel(key: string): string | null {
  return getOsmTagLabel(key) !== formatWord(key) ? tagLabel(key) : null
}

/**
 * A group with a value of its own, or several sub-tags, nests its sub-tags
 * beneath it; a lone sub-tag reads better as one prefixed row.
 */
function groupDisplay(group: TagGroup): TagGroupDisplay {
  const rootLabel = tagLabel(group.rootKey)
  const [onlySub] = group.subtags

  if (group.rootValue === undefined && group.subtags.length === 1) {
    const label = knownLabel(onlySub.fullKey) ?? `${rootLabel} · ${tagLabel(onlySub.subKey)}`
    return { id: group.rootKey, rows: [valueRow(onlySub.fullKey, label, onlySub.value)] }
  }

  const nested = group.subtags.map(sub =>
    valueRow(sub.fullKey, knownLabel(sub.fullKey) ?? tagLabel(sub.subKey), sub.value, true),
  )
  if (group.rootValue === undefined) {
    return { id: group.rootKey, caption: rootLabel, rows: nested }
  }
  return {
    id: group.rootKey,
    rows: [valueRow(group.rootKey, rootLabel, group.rootValue), ...nested],
  }
}

const displayGroups = computed(() => groupedTags.value.map(groupDisplay))

function valueCopyMessage(label: string): string {
  return t('place.osmTags.copiedMessage', { label })
}
</script>

<template>
  <PlaceSection v-if="displayGroups.length > 0">
    <template #main>
      <div class="-my-1.5 divide-y divide-border/50 text-sm">
        <dl v-for="group in displayGroups" :key="group.id" class="py-2">
          <div v-if="group.caption" class="pb-1 text-muted-foreground">
            {{ group.caption }}
          </div>
          <div
            v-for="row in group.rows"
            :key="row.id"
            class="flex min-w-0 items-baseline gap-4"
            :class="{ 'pt-1': row.nested }"
          >
            <dt
              class="w-2/5 shrink-0 text-muted-foreground"
              :class="{ 'pl-3 text-xs': row.nested }"
            >
              {{ row.label }}
            </dt>
            <dd class="min-w-0 flex-1 break-words">
              <a
                v-if="row.href"
                :href="row.href"
                target="_blank"
                rel="noopener noreferrer"
                class="break-all text-primary hover:underline"
              >
                {{ row.text }}
              </a>
              <button
                v-else
                type="button"
                class="cursor-pointer text-left"
                @click="copy(row.rawValue, valueCopyMessage(row.label))"
              >
                {{ row.text }}
              </button>
            </dd>
          </div>
        </dl>
      </div>
    </template>
  </PlaceSection>
</template>
