<script setup lang="ts">
import { computed } from 'vue'
import { GLYPH_SIZE_CLASS, type ItemIconSize } from './icon-size'

const props = withDefaults(
  defineProps<{
    name: string
    size?: ItemIconSize
  }>(),
  {
    size: 'md',
  },
)

// Import all maki SVGs as raw strings at build time
const svgModules = import.meta.glob(
  '/node_modules/@mapbox/maki/icons/*.svg',
  { query: '?raw', import: 'default', eager: true },
) as Record<string, string>

// Build a lookup map: icon name -> SVG string
const svgMap: Record<string, string> = {}
for (const [path, svg] of Object.entries(svgModules)) {
  const name = path.split('/').pop()?.replace('.svg', '') || ''
  svgMap[name] = svg
}

const svgContent = computed(() => {
  return svgMap[props.name] || svgMap['marker'] || ''
})
</script>

<template>
  <div
    :class="GLYPH_SIZE_CLASS[size]"
    class="inline-flex items-center justify-center shrink-0 [&>svg]:w-full [&>svg]:h-full [&>svg]:fill-current"
    v-html="svgContent"
  />
</template>
