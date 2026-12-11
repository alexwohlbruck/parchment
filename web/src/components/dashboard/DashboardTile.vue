<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { Card } from '@/components/ui/card'
import { ItemIcon } from '@/components/ui/item-icon'
import TileStatusIndicator from '@/components/dashboard/TileStatusIndicator.vue'
import type { ThemeColor } from '@/lib/color/theme-color'
import type { TileStatus } from '@/lib/dashboard/tile-status'

const props = defineProps<{
  icon: string
  color: ThemeColor
  label: string
  /** Shown under the label when there's no status. */
  detail?: string | number
  status?: TileStatus | null
}>()

const { t } = useI18n()

const statusText = computed(() => {
  const text = props.status?.text
  if (!text) return null
  return text.count === undefined ? t(text.key, text.params ?? {}) : t(text.key, text.params ?? {}, text.count)
})
</script>

<template>
  <Card
    class="p-3 flex items-center gap-3 hover:bg-secondary/40 transition-colors cursor-pointer border"
  >
    <ItemIcon :icon="icon" :color="color" size="sm" variant="ghost" />
    <div class="flex flex-col min-w-0">
      <span class="font-medium text-sm">{{ label }}</span>
      <span
        v-if="statusText"
        class="text-xs truncate"
        :class="status?.error ? 'text-destructive' : 'text-muted-foreground'"
      >{{ statusText }}</span>
      <span v-else-if="detail" class="text-xs text-muted-foreground">{{ detail }}</span>
    </div>
    <TileStatusIndicator v-if="status && status.indicator !== 'none'" :status="status" />
    <slot />
  </Card>
</template>
