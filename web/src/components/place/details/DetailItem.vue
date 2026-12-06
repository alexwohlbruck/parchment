<script setup lang="ts">
import { computed, type Component } from 'vue'
import { useI18n } from 'vue-i18n'
import { safeHref } from '@/lib/safe-href'
import DetailActions from './DetailActions.vue'

const props = defineProps<{
  icon: Component
  label?: string
  value?: string
  description?: string
  copyValue?: string
  osmUrl?: string
  coordinates?: { lat: number; lng: number } | null
  href?: string
  target?: string
  color?: string
}>()

const { t } = useI18n()

const linkHref = computed(() => safeHref(props.href))
const copyMessage = computed(() =>
  props.label ? t('place.osmTags.copiedMessage', { label: props.label }) : undefined,
)
</script>

<template>
  <div class="flex gap-3 items-center group min-w-0">
    <component
      :is="icon"
      class="size-4 shrink-0"
      :class="color || 'text-muted-foreground'"
    />
    <div class="flex flex-col flex-1 min-w-0">
      <slot>
        <template v-if="value">
          <div :class="[color, { 'text-primary': linkHref }]">
            <div class="truncate">
              <a
                v-if="linkHref"
                :href="linkHref"
                :target="target"
                class="hover:underline"
                rel="noopener noreferrer"
              >
                {{ value }}
              </a>
              <span v-else>{{ value }}</span>
            </div>
          </div>
          <div
            v-if="description"
            class="text-sm text-muted-foreground truncate"
          >
            {{ description }}
          </div>
        </template>
      </slot>
    </div>
    <DetailActions
      :copy-value="copyValue"
      :copy-message="copyMessage"
      :osm-url="osmUrl"
      :coordinates="coordinates"
    />
  </div>
</template>
