<script lang="ts" setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { AppRoute } from '@/router/app-route'
import { Dialog, DialogContent, DialogTitle } from '@/components/ui/dialog'

const { t } = useI18n()

const router = useRouter()

// Follow the committed route, including direct links and browser history.
// A pending or cancelled navigation must not open an empty dialog or hide Settings.
const dialogOpen = computed(() => !!router.currentRoute.value.meta.dialog)

/** Only a close the user asked for returns to the map; a link out of the dialog keeps its destination. */
function onOpenChange(open: boolean) {
  if (!open && dialogOpen.value) router.push({ name: AppRoute.MAP })
}

/**
 * Reka-ui's Dialog closes on any "interaction outside" — including
 * clicks / focus moves into the Sonner toast portal that sits as a
 * sibling of this dialog. Without this guard, tapping a toast's
 * action button, swiping one to dismiss, or clicking the close × on
 * a toast all bubble back to the dialog as outside interactions and
 * kick the user back to the map.
 *
 * We treat anything inside `[data-sonner-toaster]` as "still inside"
 * for close-intent purposes.
 */
function isTargetInsideToast(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false
  return !!target.closest('[data-sonner-toaster]')
}

function keepOpenForToast(event: Event) {
  const original = (event as CustomEvent<{ originalEvent: Event }>).detail
    ?.originalEvent
  if (isTargetInsideToast(original?.target ?? null)) event.preventDefault()
}
</script>

<template>
  <Dialog :open="dialogOpen" @update:open="onOpenChange">
    <DialogContent
      no-padding
      show-close-button
      class="h-full sm:h-[90vh] max-w-full sm:max-w-[80vw] pt-[env(safe-area-inset-top)] border-none md:border"
      @pointer-down-outside="keepOpenForToast"
      @focus-outside="keepOpenForToast"
    >
      <DialogTitle class="sr-only">{{ t('settings.title') }}</DialogTitle>
      <div class="overflow-y-auto overflow-x-hidden h-full rounded-[inherit]">
        <router-view name="dialogContent"></router-view>
      </div>
    </DialogContent>
  </Dialog>
</template>
