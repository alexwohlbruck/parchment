<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { Button } from '@/components/ui/button'
import { Textarea } from '@/components/ui/textarea'
import { MessageSquareIcon, SendIcon } from 'lucide-vue-next'

const props = defineProps<{
  lat: number
  lng: number
  initialText?: string
  isSubmitting: boolean
}>()

const emit = defineEmits<{
  submit: [text: string]
}>()

const { t } = useI18n()

const MIN_ROWS = 4
const MAX_ROWS = 20

const text = ref(props.initialText ?? '')
/** Tall enough to show a prefilled note, such as a list of suggested tags, with room for its lines to wrap. */
const rows = computed(() => Math.min(MAX_ROWS, Math.max(MIN_ROWS, text.value.split('\n').length + 3)))
</script>

<template>
  <PanelLayout>
    <!-- Header -->
    <div class="flex items-start gap-2 mb-4">
      <div class="flex items-center gap-2 min-w-0">
        <div
          class="size-8 rounded-full flex items-center justify-center shrink-0"
          :style="{ backgroundColor: 'hsl(var(--primary))' }"
        >
          <MessageSquareIcon class="size-4 text-primary-foreground" />
        </div>
        <div class="min-w-0">
          <h2 class="text-lg font-semibold leading-tight">
            {{ t('notes.createNote') }}
          </h2>
          <span class="text-xs text-muted-foreground">
            {{ lat.toFixed(5) }}, {{ lng.toFixed(5) }}
          </span>
        </div>
      </div>
    </div>

    <p class="text-sm text-muted-foreground mb-3">
      {{ t('notes.createDescription') }}
    </p>

    <!-- Note text input -->
    <div class="space-y-3 mt-auto">
      <Textarea
        v-model="text"
        :placeholder="t('notes.createPlaceholder')"
:rows="rows"
        class="resize-none"
      />
      <Button
        type="button"
        :icon="SendIcon"
        :loading="isSubmitting"
        :disabled="!text.trim() || isSubmitting"
        class="w-full"
        @click="emit('submit', text.trim())"
      >
        {{ t('notes.submitNote') }}
      </Button>
    </div>
  </PanelLayout>
</template>
