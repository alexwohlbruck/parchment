<script setup lang="ts">
import { computed } from 'vue'
import { ItemIcon, IconBadgeStack } from '@/components/ui/item-icon'
import { usePlaceBadges } from '@/composables/library/usePlaceBadges'
import type { Bookmark } from '@/types/library.types'
import type { IconBadge } from '@/types/app.types'

defineOptions({ inheritAttrs: false })

const props = defineProps<{
  placeId?: string | null
  bookmark?: Bookmark
  /** Already resolved, for callers that computed them alongside the rest of the row. */
  badges?: IconBadge[]
  /** The collection on screen, whose badge every row would repeat. */
  exceptCollectionId?: string
}>()

const placeBadges = usePlaceBadges()

const resolved = computed(() => {
  if (props.badges) return props.badges
  if (props.bookmark) return placeBadges.forBookmark(props.bookmark, props.exceptCollectionId)
  return placeBadges.forPlace(props.placeId, props.exceptCollectionId)
})
</script>

<template>
  <span class="relative isolate inline-flex shrink-0">
    <ItemIcon v-bind="$attrs" />
    <IconBadgeStack v-if="resolved.length" :badges="resolved" />
  </span>
</template>
