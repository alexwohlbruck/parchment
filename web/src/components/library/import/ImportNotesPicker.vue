<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { MessageSquarePlusIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Checkbox } from '@/components/ui/checkbox'
import { H6 } from '@/components/ui/typography'
import Caption from '@/components/ui/typography/Caption.vue'
import { AppRoute } from '@/router/app-route'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { IntegrationId } from '@/types/integrations.types'
import { MAX_IMPORT_NOTES, type UnmappedPlace } from '@/composables/library/useLibraryImport'
import type { ImportNoteOutcome } from '@/services/library/import.service'

const props = defineProps<{
  places: UnmappedPlace[]
  outcomes: ImportNoteOutcome[] | null
  busy: boolean
}>()

const emit = defineEmits<{ submit: [places: UnmappedPlace[]] }>()

const router = useRouter()
const integrationsStore = useIntegrationsStore()
const osmConnected = computed(() => Boolean(integrationsStore.getIntegrationConfig(IntegrationId.OPENSTREETMAP_ACCOUNT)))

// Notes are public and carry the user's OSM name, so nothing is picked for them.
const picked = ref<string[]>([])
const full = computed(() => picked.value.length >= MAX_IMPORT_NOTES)

const tally = computed(() => {
  const counts: Partial<Record<ImportNoteOutcome, number>> = {}
  for (const outcome of props.outcomes ?? []) counts[outcome] = (counts[outcome] ?? 0) + 1
  return counts
})

function toggle(key: string, checked: boolean) {
  picked.value = checked ? [...picked.value, key] : picked.value.filter(k => k !== key)
}

function submit() {
  emit('submit', props.places.filter(place => picked.value.includes(place.key)))
}

function connectOsm() {
  router.push({ name: AppRoute.INTEGRATIONS, query: { integration: IntegrationId.OPENSTREETMAP_ACCOUNT } })
}
</script>

<template>
  <div class="flex flex-col gap-3">
    <div>
      <H6>{{ $t('libraryImport.notes.title', { count: places.length }, places.length) }}</H6>
      <Caption>{{ $t('libraryImport.notes.description', { max: MAX_IMPORT_NOTES }) }}</Caption>
    </div>

    <template v-if="outcomes">
      <Caption>
        <template v-for="(count, outcome, index) in tally" :key="outcome">
          <template v-if="index"> · </template>{{ $t(`libraryImport.notes.outcomes.${outcome}`, { count }, count ?? 0) }}
        </template>
      </Caption>
    </template>

    <template v-else-if="!osmConnected">
      <div>
        <Button variant="outline" size="sm" @click="connectOsm">
          {{ $t('libraryImport.notes.connect') }}
        </Button>
      </div>
    </template>

    <template v-else>
      <div class="flex flex-col gap-2 max-h-64 overflow-y-auto">
        <label
          v-for="place in places"
          :key="place.key"
          class="flex items-center gap-3 cursor-pointer"
          :class="{ 'opacity-50 cursor-default': full && !picked.includes(place.key) }"
        >
          <Checkbox
            :model-value="picked.includes(place.key)"
            :disabled="full && !picked.includes(place.key)"
            @update:model-value="toggle(place.key, $event === true)"
          />
          <span class="text-sm truncate">{{ place.name }}</span>
        </label>
      </div>
      <div>
        <Button
          variant="outline"
          :icon="MessageSquarePlusIcon"
          :loading="busy"
          :disabled="!picked.length"
          @click="submit"
        >
          {{ $t('libraryImport.notes.submit', { count: picked.length }, picked.length) }}
        </Button>
      </div>
    </template>
  </div>
</template>
