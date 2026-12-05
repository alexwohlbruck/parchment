<script setup lang="ts">
import SheetStickyHeader from '@/components/sheet/SheetStickyHeader.vue'
import SheetTitleBar from '@/components/sheet/SheetTitleBar.vue'

/**
 * Sheet layout with a sticky header containing back button, title, and optional
 * actions. Use this for detail views that need navigation.
 *
 * Like every panel layout this is a plain column that grows with its content —
 * the host sheet owns the scroll surface. See the layout contract in
 * `components/sheet/BottomSheet.vue`.
 */
defineProps<{
  title?: string
  showBackButton?: boolean
  /**
   * Size the host sheet's collapsed (peek) detent to this header, so a
   * minimized sheet shows exactly the title bar and nothing of the body.
   * No-op outside a dynamic-peek bottom sheet.
   */
  peekHeader?: boolean
}>()

const emit = defineEmits<{
  back: []
}>()
</script>

<template>
  <!-- pt: start content on the header's dock line, never above it — see
       PanelLayout for why a sticky header that gets pushed down covers the
       content after it. -->
  <div class="min-h-full flex flex-col pt-[var(--sheet-sticky-top,0px)]">
    <SheetStickyHeader
      :peek="!!peekHeader"
      :solid="false"
      class="bg-background/80 backdrop-blur-xl border-b border-border/50"
    >
      <SheetTitleBar
        :title="title"
        :show-back="!!showBackButton"
        size="lg"
        class="px-4 py-3"
        @back="emit('back')"
      >
        <template #title><slot name="title" /></template>
        <template #actions><slot name="actions" /></template>
      </SheetTitleBar>
    </SheetStickyHeader>

    <!-- Content -->
    <div class="flex-1 pt-2 pb-4">
      <div class="px-4">
        <slot />
      </div>
    </div>
  </div>
</template>
