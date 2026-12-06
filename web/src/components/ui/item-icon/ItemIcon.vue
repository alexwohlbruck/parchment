<script setup lang="ts">
import { computed } from 'vue'
import { getThemeColorClasses, getThemeColorGhostClasses, type ThemeColor } from '@/lib/color/theme-color'
import { getCustomColorTint } from '@/lib/color/color-tint'
import { resolveLucideIcon } from '@/lib/icons/lucide-icon'
import { FolderIcon } from 'lucide-vue-next'
import MakiIcon from './MakiIcon.vue'
import { GLYPH_SIZE_CLASS, type ItemIconSize } from './icon-size'
import { useThemeStore } from '@/stores/theme.store'
import type { IconPack } from '@/types/icon.types'

const themeStore = useThemeStore()

const props = withDefaults(
  defineProps<{
    icon?: string
    color?: ThemeColor
    size?: ItemIconSize
    variant?: 'solid' | 'ghost'
    plain?: boolean
    iconPack?: IconPack
    customColor?: string // Direct CSS color value (overrides ThemeColor)
    shape?: 'square' | 'circle' // Shape of the container
    imageUrl?: string // When set, renders this image instead of an icon glyph (e.g. a brand logo)
  }>(),
  {
    icon: 'Folder',
    color: 'cobalt',
    size: 'md',
    variant: 'solid',
    plain: false,
    iconPack: 'lucide',
    shape: 'square',
  },
)

const CONTAINER_SIZE_CLASS: Record<ItemIconSize, string> = {
  '2xs': 'size-4',
  xs: 'size-5',
  sm: 'size-8',
  md: 'size-10',
  lg: 'size-12',
}

const hasImage = computed(() => !!props.imageUrl)
const isMaki = computed(() => props.iconPack === 'maki')

const iconComponent = computed(() =>
  isMaki.value ? null : (resolveLucideIcon(props.icon) ?? FolderIcon),
)

const useCustomColor = computed(() => !!props.customColor && !props.plain)

const colorClasses = computed(() => {
  // A logo image sits on a neutral surface so transparent logos read cleanly.
  if (hasImage.value) return 'bg-background border overflow-hidden'
  if (props.plain || useCustomColor.value) return ''

  if (props.variant === 'ghost') {
    return getThemeColorGhostClasses(props.color)
  }

  return getThemeColorClasses(props.color)
})

/**
 * A custom colour is tinted like a themed one: a light background with a dark
 * glyph of the same hue, inverted in dark mode.
 */
const customColorStyle = computed(() => {
  if (hasImage.value) return {}
  if (!useCustomColor.value) return {}

  const color = props.customColor!
  const tint = getCustomColorTint(color, props.variant, themeStore.isDark)
  // Unparseable colour — fall back to painting it raw rather than rendering
  // an untinted, invisible glyph.
  if (!tint) return { backgroundColor: color, color: '#fff' }

  if (props.variant === 'ghost') {
    // Translucent wash rather than an opaque tint, so the tile settles onto
    // whatever surface it sits on. Matches `bg-{c}-500/10` and its dark /20.
    return {
      backgroundColor: `color-mix(in srgb, ${color} ${themeStore.isDark ? 20 : 10}%, transparent)`,
      color: tint.foreground,
    }
  }

  return { backgroundColor: tint.background!, color: tint.foreground }
})

const shapeClass = computed(() => {
  return props.shape === 'circle' ? 'rounded-full' : 'rounded-md'
})
</script>

<template>
  <div
    class="flex items-center justify-center shrink-0"
    :class="[CONTAINER_SIZE_CLASS[size], colorClasses, shapeClass]"
    :style="customColorStyle"
  >
    <img
      v-if="hasImage"
      :src="imageUrl"
      alt=""
      class="w-full h-full object-contain p-0.5"
    />
    <MakiIcon
      v-else-if="isMaki"
      :name="icon"
      :size="size"
      class="fill-current"
    />
    <component
      v-else
      :is="iconComponent"
      :class="GLYPH_SIZE_CLASS[size]"
    />
  </div>
</template>
