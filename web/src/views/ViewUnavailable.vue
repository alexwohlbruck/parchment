<script setup lang="ts">
/**
 * Shown when a view's chunk couldn't be loaded: offline before it was ever
 * opened, or a stale chunk hash after a deploy. A full reload requires an
 * explicit click. Reconnecting only retries the client-side navigation.
 */
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { EmptyState } from '@/components/ui/empty-state'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { useConnectivity } from '@/composables/useConnectivity'

const guidance = useGuidanceStore()
const route = useRoute()
const router = useRouter()
const { t } = useI18n()
const { isOffline, onReconnected } = useConnectivity()

const target = computed(() => {
  const from = route.query.from
  // The recovery URL can also be opened directly. Never accept an external redirect.
  if (typeof from !== 'string' || !from.startsWith('/')) return '/'
  try {
    const url = new URL(from, window.location.origin)
    if (url.origin !== window.location.origin || url.pathname.startsWith('//')) return '/'
    return url.pathname + url.search + url.hash
  } catch {
    return '/'
  }
})

function retry() {
  return router.replace(target.value)
}

function reload() {
  if (!guidance.isActive && !isOffline.value) window.location.assign(target.value)
}

onReconnected(retry)
</script>

<template>
  <PanelLayout>
    <EmptyState
      :title="t('offline.viewUnavailable.title')"
      :description="t(guidance.isActive ? 'offline.viewUnavailable.guidance' : 'offline.viewUnavailable.description')"
      :offline="isOffline"
      class="mt-20"
      @retry="retry"
    >
      <Button v-if="!guidance.isActive" size="sm" variant="outline" @click="reload">
        {{ t('offline.viewUnavailable.reload') }}
      </Button>
    </EmptyState>
  </PanelLayout>
</template>
