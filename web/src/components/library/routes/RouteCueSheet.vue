<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { ChevronDownIcon } from 'lucide-vue-next'
import { useUnits } from '@/composables/useUnits'
import { Collapsible, CollapsibleContent, CollapsibleTrigger } from '@/components/ui/collapsible'
import { SectionHeader } from '@/components/ui/section-header'
import ManeuverIcon from '@/components/directions/ManeuverIcon.vue'
import { maneuverKind } from '@/lib/directions/maneuver'
import type { RouteCue } from '@/types/routes.types'

const props = defineProps<{ cues: RouteCue[] }>()
const emit = defineEmits<{ select: [cue: RouteCue] }>()

const { t } = useI18n()
const { formatDistance } = useUnits()
const open = ref(false)

const rows = computed(() =>
  props.cues.map((cue, i) => ({
    cue,
    kind: maneuverKind(cue),
    sincePrevious: i > 0 ? cue.startDistance - props.cues[i - 1].startDistance : null,
  })),
)
</script>

<template>
  <Collapsible v-model:open="open">
    <CollapsibleTrigger as-child>
      <SectionHeader :title="t('library.routeInsights.turns')" :count="cues.length" clickable>
        <template #trailing>
          <ChevronDownIcon
            class="size-4 shrink-0 text-muted-foreground transition-transform group-hover:text-foreground"
            :class="open && 'rotate-180'"
          />
        </template>
      </SectionHeader>
    </CollapsibleTrigger>
    <CollapsibleContent>
      <ol class="-mx-1.5 mt-1">
        <li v-for="(row, index) in rows" :key="index">
          <button
            type="button"
            class="w-full flex items-center gap-3 rounded-md px-1.5 py-1.5 text-left transition-colors hover:bg-muted/60"
            @click="emit('select', row.cue)"
          >
            <ManeuverIcon :kind="row.kind" :exit="row.cue.exitNumber" class="size-4 shrink-0 text-muted-foreground" />
            <span class="min-w-0 flex-1 text-sm truncate">{{ row.cue.text }}</span>
            <span class="shrink-0 text-right tabular-nums leading-tight">
              <span v-if="row.sincePrevious !== null" class="block text-xs">
                {{ formatDistance(row.sincePrevious) }}
              </span>
              <span class="block text-[11px] text-muted-foreground">
                {{ formatDistance(row.cue.startDistance) }}
              </span>
            </span>
          </button>
        </li>
      </ol>
    </CollapsibleContent>
  </Collapsible>
</template>
