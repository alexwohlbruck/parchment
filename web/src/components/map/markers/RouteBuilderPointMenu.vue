<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { FlagIcon, MoveUpRightIcon, RouteIcon, Trash2Icon } from 'lucide-vue-next'
import { Popover, PopoverContent, PopoverTrigger } from '@/components/ui/popover'
import type { RouteBuilderPointMenu } from '@/services/layers/markers/route-builder-layer'

/** Wraps a route builder handle: tap or right-click for its actions, Delete to remove it. */
const props = defineProps<{ menu?: RouteBuilderPointMenu }>()

const { t } = useI18n()
const open = ref(false)

function run(action: () => void) {
  open.value = false
  action()
}

function onKeydown(event: KeyboardEvent) {
  if (!props.menu || (event.key !== 'Delete' && event.key !== 'Backspace')) return
  event.preventDefault()
  event.stopPropagation()
  props.menu.remove()
}
</script>

<template>
  <slot v-if="!menu" />
  <Popover v-else v-model:open="open" modal>
    <PopoverTrigger as-child>
      <div
        class="route-point-trigger"
        tabindex="0"
        :aria-label="menu.label"
        @click.stop
        @contextmenu.prevent.stop="open = true"
        @keydown="onKeydown"
      >
        <slot />
      </div>
    </PopoverTrigger>
    <PopoverContent
      class="w-auto min-w-44 p-1"
      side="top"
      :side-offset="10"
      @open-auto-focus.prevent
    >
      <p class="px-2 pt-1 pb-1.5 text-xs text-muted-foreground truncate max-w-56">
        {{ menu.label }}
      </p>
      <button
        v-if="menu.startHere"
        class="route-point-item hover:bg-accent focus-visible:bg-accent"
        @click="run(menu.startHere)"
      >
        <FlagIcon /> {{ t('library.routeBuilder.point.startHere') }}
      </button>
      <button
        v-if="menu.legPathMode"
        class="route-point-item hover:bg-accent focus-visible:bg-accent"
        @click="run(menu.toggleLegPathMode!)"
      >
        <template v-if="menu.legPathMode === 'snap'">
          <MoveUpRightIcon /> {{ t('library.routeBuilder.point.straightToHere') }}
        </template>
        <template v-else>
          <RouteIcon /> {{ t('library.routeBuilder.point.roadsToHere') }}
        </template>
      </button>
      <button class="route-point-item hover:bg-accent focus-visible:bg-accent text-destructive" @click="run(menu.remove)">
        <Trash2Icon /> {{ t('library.routeBuilder.point.remove') }}
      </button>
    </PopoverContent>
  </Popover>
</template>

<style scoped>
.route-point-trigger {
  /* A finger-sized target around a small dot. */
  padding: 12px;
  margin: -12px;
  border-radius: 9999px;
  outline: none;
}
.route-point-trigger:focus-visible > :first-child {
  box-shadow: 0 0 0 3px color-mix(in oklab, var(--color-cobalt-500, #2563eb) 45%, transparent);
}
.route-point-item {
  display: flex;
  width: 100%;
  align-items: center;
  gap: 0.5rem;
  border-radius: 0.25rem;
  padding: 0.5rem;
  font-size: 0.875rem;
  text-align: left;
  outline: none;
}
.route-point-item :deep(svg) {
  width: 1rem;
  height: 1rem;
  flex-shrink: 0;
}
</style>
