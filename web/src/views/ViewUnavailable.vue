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
// Browser reloads are specific to this view. The native apps have their own
// recovery actions using the shared offline copy.
const { t } = useI18n()
const { t: web } = useI18n({
  useScope: 'local',
  messages: {
    "en-US": {
      "description": "Reload the app to open this page. Save any unfinished work first.",
      "guidance": "Finish navigation before reloading this page.",
      "reload": "Reload app"
    },
    "es-ES": {
      "description": "Vuelve a cargar la aplicación para abrir esta página. Guarda antes los cambios pendientes.",
      "guidance": "Termina la navegación antes de volver a cargar esta página.",
      "reload": "Recargar aplicación"
    }
  },
})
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
      :description="web(guidance.isActive ? 'guidance' : 'description')"
      :offline="isOffline"
      class="mt-20"
      @retry="retry"
    >
      <Button v-if="!guidance.isActive" size="sm" variant="outline" @click="reload">
        {{ web('reload') }}
      </Button>
    </EmptyState>
  </PanelLayout>
</template>
