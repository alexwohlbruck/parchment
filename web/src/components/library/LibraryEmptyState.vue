<script setup lang="ts">
import { computed } from 'vue'
import { Button } from '@/components/ui/button'
import { PlusIcon, type LucideIcon } from 'lucide-vue-next'
import { useI18n } from 'vue-i18n'
import type { RouteLocationRaw } from 'vue-router'
import { capitalize } from '@/lib/string'
import { EmptyState as BaseEmptyState } from '@/components/ui/empty-state'

export type LibraryEntityId = 'bookmarks' | 'collections' | 'routes' | 'layers' | 'canvases' | 'trips'

/**
 * The library's flavour of `EmptyState`: the wording and the Add action are
 * derived from the entity id, so a tab only has to name what it lists.
 */
const props = withDefaults(
  defineProps<{
    icon: LucideIcon
    entityId: LibraryEntityId
    /** The list is empty because the fetch couldn't run, not truly empty. */
    offline?: boolean
    /** Where the Add action leads; without it the action emits `add`. */
    to?: RouteLocationRaw
    /** Keep the Add action while offline, for entities the sync queue can create. */
    offlineActions?: boolean
  }>(),
  { offline: false, offlineActions: false },
)

const emit = defineEmits<{ retry: []; add: [] }>()

const { t } = useI18n()

const title = computed(() =>
  capitalize(
    t('library.empty.message', {
      entityPlural: t(`library.entities.${props.entityId}.title.plural`),
    }),
  ),
)
const actionLabel = computed(() =>
  capitalize(
    t('library.empty.action', {
      entitySingular: t(`library.entities.${props.entityId}.title.singular`),
    }),
  ),
)
</script>

<template>
  <BaseEmptyState
    :icon="icon"
    :title="title"
    :offline="offline"
    :offline-actions="offlineActions"
    class="mt-24"
    @retry="emit('retry')"
  >
    <Button v-if="to" variant="outline" size="sm" class="gap-1.5" as-child>
      <RouterLink :to="to">
        <PlusIcon class="size-3" />
        {{ actionLabel }}
      </RouterLink>
    </Button>
    <Button v-else variant="outline" size="sm" class="gap-1.5" @click="emit('add')">
      <PlusIcon class="size-3" />
      {{ actionLabel }}
    </Button>
    <slot name="extra" />
  </BaseEmptyState>
</template>
