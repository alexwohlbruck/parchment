<script setup lang="ts">
import { computed, ref, type Component } from 'vue'
import { useRouter } from 'vue-router'
import { RouteIcon, SplineIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { readRouteFile } from '@/services/library/route-files.service'
import { useRouteBuilderStore } from '@/stores/library/route-builder.store'
import { trackWaypoints, type ImportedTrack } from '@/lib/library/route-import'
import { AppRoute } from '@/router/app-route'

const router = useRouter()
const store = useRouteBuilderStore()

const input = ref<HTMLInputElement | null>(null)
const track = ref<ImportedTrack | null>(null)
const followRoads = ref(false)
const open = computed({
  get: () => !!track.value,
  set: value => {
    if (!value) track.value = null
  },
})

const choices: { followRoads: boolean; label: string; icon: Component }[] = [
  { followRoads: false, label: 'Keep the track as drawn', icon: SplineIcon },
  { followRoads: true, label: 'Redraw it along roads', icon: RouteIcon },
]

function pick() {
  input.value?.click()
}

async function onFile(event: Event) {
  const target = event.target as HTMLInputElement
  const file = target.files?.[0]
  target.value = ''
  if (!file) return
  followRoads.value = false
  track.value = await readRouteFile(file)
}

function confirm() {
  if (!track.value) return
  store.pendingImport = {
    name: track.value.name,
    waypoints: trackWaypoints(track.value, followRoads.value),
  }
  track.value = null
  router.push({ name: AppRoute.ROUTE_BUILDER })
}

defineExpose({ pick })
</script>

<template>
  <input
    ref="input"
    type="file"
    accept=".gpx,.kml"
    class="hidden"
    @change="onFile"
  />
  <Dialog v-model:open="open">
    <DialogContent class="sm:max-w-sm">
      <DialogHeader>
        <DialogTitle>Import {{ track?.name }}</DialogTitle>
        <DialogDescription>You can change any part of it after.</DialogDescription>
      </DialogHeader>
      <div class="grid gap-1.5">
        <button
          v-for="choice in choices"
          :key="choice.label"
          type="button"
          class="flex items-center gap-3 rounded-md border px-3 py-2.5 text-left text-sm transition-colors"
          :class="
            followRoads === choice.followRoads
              ? 'border-primary bg-accent'
              : 'hover:bg-accent/50'
          "
          :aria-pressed="followRoads === choice.followRoads"
          @click="followRoads = choice.followRoads"
        >
          <component :is="choice.icon" class="size-4 text-muted-foreground" />
          {{ choice.label }}
        </button>
      </div>
      <DialogFooter>
        <Button @click="confirm">Open in route builder</Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>
</template>
