<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { SparklesIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Spinner } from '@/components/ui/spinner'
import { useMapStyleService } from '@/services/map-style/map-style.service'
import type { MapStylePalette } from '@/types/map-style.types'

const emit = defineEmits<{ designed: [style: { name: string; palette: MapStylePalette }] }>()

const { t } = useI18n()
const { designStyle } = useMapStyleService()
const description = ref('')
const designing = ref(false)
const error = ref<string | null>(null)

async function design() {
  const text = description.value.trim()
  if (!text || designing.value) return
  designing.value = true
  error.value = null
  try {
    emit('designed', await designStyle(text))
  } catch (e: any) {
    error.value = e?.response?.data?.message ?? t('mapStyles.describe.failed')
  } finally {
    designing.value = false
  }
}
</script>

<template>
  <form class="flex flex-col gap-1.5" @submit.prevent="design">
    <div class="flex gap-2">
      <Input v-model="description" :placeholder="t('mapStyles.describe.placeholder')" :disabled="designing" maxlength="300" />
      <Button type="submit" variant="secondary" class="shrink-0 gap-1.5" :disabled="!description.trim() || designing">
        <Spinner v-if="designing" class="size-4" />
        <SparklesIcon v-else class="size-4" />
        {{ t('mapStyles.describe.action') }}
      </Button>
    </div>
    <p v-if="error" class="px-1 text-sm text-destructive">{{ error }}</p>
  </form>
</template>
