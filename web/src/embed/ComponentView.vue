<script setup lang="ts">
/**
 * One app component, on its own, for a host page to frame.
 *
 * The component is the app's own (see `components.ts`); this only gives it a
 * transparent page, the app's theme, and reports its height so the host can
 * size the frame to fit — the host cannot measure inside a cross-origin
 * iframe, and a fixed height either crops the component or leaves a gap.
 */
import { onBeforeUnmount, onMounted, useTemplateRef } from 'vue'
import { useThemeStore } from '@/stores/theme.store'
import { sendToHost as send } from './host'
import type { ShowcaseEntry } from './showcase-loader'

/** Loaded before mounting (main.ts), so the view exists from the first render. */
const props = defineProps<{ entry: ShowcaseEntry | null }>()

const params = new URLSearchParams(location.search)
const name = params.get('name') ?? ''
/** Room the host left round the frame for shadows (px): padding on every side. */
const bleed = Math.max(0, Math.min(160, Number(params.get('bleed')) || 0))
const view = props.entry?.render()

const themeStore = useThemeStore()
themeStore.isDark = params.get('theme') === 'dark'
themeStore.initAccentColor()

const root = useTemplateRef<HTMLDivElement>('root')

/**
 * The component never scrolls itself (the host sizes the frame to fit it),
 * so every wheel turned over it belongs to the page around it. Lines and
 * pages converted to pixels, as the browser would have.
 */
function onWheel(e: WheelEvent) {
  const unit = e.deltaMode === 1 ? 16 : e.deltaMode === 2 ? window.innerHeight : 1
  send({ type: 'wheel', deltaX: e.deltaX * unit, deltaY: e.deltaY * unit })
}

/**
 * A vertical swipe over the component is the page's too, but a frame keeps
 * its touches: the page never sees them. So it is handed on as wheel steps,
 * as a wheel would be. Sideways swipes (a row of chips) stay the
 * component's; a swipe is one or the other, decided by its first move.
 */
let touch: { x: number; y: number; vertical: boolean | null } | null = null
function onTouchStart(e: TouchEvent) {
  const t = e.touches[0]
  touch = e.touches.length === 1 && t ? { x: t.clientX, y: t.clientY, vertical: null } : null
}
function onTouchMove(e: TouchEvent) {
  const t = e.touches[0]
  if (!touch || !t) return
  const dx = touch.x - t.clientX
  const dy = touch.y - t.clientY
  if (touch.vertical === null) {
    if (Math.abs(dx) < 4 && Math.abs(dy) < 4) return
    touch.vertical = Math.abs(dy) > Math.abs(dx)
  }
  if (!touch.vertical) return
  if (e.cancelable) e.preventDefault()
  touch.x = t.clientX
  touch.y = t.clientY
  if (dy) send({ type: 'wheel', deltaX: 0, deltaY: dy })
}
const onTouchEnd = () => (touch = null)

let observer: ResizeObserver | undefined
onMounted(() => {
  window.addEventListener('wheel', onWheel, { passive: true })
  window.addEventListener('touchstart', onTouchStart, { passive: true })
  window.addEventListener('touchmove', onTouchMove, { passive: false })
  window.addEventListener('touchend', onTouchEnd)
  window.addEventListener('touchcancel', onTouchEnd)
  if (!root.value) return
  // The root's own box misses whatever its children push past it — a shadow,
  // a slider's thumb, a focus ring — so the content's full scroll height is
  // measured as well, and the larger wins.
  const measure = () => {
    const el = root.value!
    send({ type: 'size', height: Math.ceil(Math.max(el.getBoundingClientRect().height, el.scrollHeight)) })
  }
  observer = new ResizeObserver(measure)
  observer.observe(root.value)
  for (const child of Array.from(root.value.children)) observer.observe(child)
  send({ type: 'ready' })
})
onBeforeUnmount(() => {
  observer?.disconnect()
  window.removeEventListener('wheel', onWheel)
  window.removeEventListener('touchstart', onTouchStart)
  window.removeEventListener('touchmove', onTouchMove)
  window.removeEventListener('touchend', onTouchEnd)
  window.removeEventListener('touchcancel', onTouchEnd)
})
</script>

<template>
  <!-- flow-root and a hair of padding: margins and shadows at the edges stay
       inside the measured box instead of being cropped by the frame. -->
  <div ref="root" class="flow-root text-foreground" :class="!bleed && 'px-px py-1'" :style="bleed ? { padding: `${bleed}px` } : undefined">
    <component :is="view" v-if="view" />
    <p v-else class="p-4 text-sm text-muted-foreground">No component named “{{ name }}”.</p>
  </div>
</template>
