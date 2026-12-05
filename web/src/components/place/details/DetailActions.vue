<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { ExternalLinkIcon } from 'lucide-vue-next'
import CopyButton from '@/components/ui/copy-button/CopyButton.vue'

const props = defineProps<{
  copyValue?: string
  copyMessage?: string
  osmUrl?: string
  coordinates?: { lat: number; lng: number } | null
}>()

const { t } = useI18n()

const osmHref = computed(() =>
  props.osmUrl && props.coordinates
    ? `${props.osmUrl}#map=19/${props.coordinates.lat}/${props.coordinates.lng}`
    : props.osmUrl,
)
</script>

<template>
  <div
    v-if="copyValue || osmUrl"
    class="flex shrink-0 opacity-0 transition-opacity group-hover:opacity-100 focus-within:opacity-100"
  >
    <CopyButton v-if="copyValue" :text="copyValue" :message="copyMessage" />
    <a
      v-if="osmHref"
      :href="osmHref"
      target="_blank"
      rel="noopener noreferrer"
      class="p-1 hover:bg-muted rounded"
      :title="t('place.details.viewOnOpenStreetMap')"
      :aria-label="t('place.details.viewOnOpenStreetMap')"
    >
      <ExternalLinkIcon class="w-4 h-4 text-muted-foreground" />
    </a>
  </div>
</template>
