<script setup lang="ts">
import { computed, ref, watchEffect } from 'vue'
import { useI18n } from 'vue-i18n'
import { Check } from 'lucide-vue-next'
import { Input } from '@/components/ui/input'
import { pickCheckPosition, sameRecoveryWord } from '@/lib/identity/recovery-words'

const props = defineProps<{ words: string[] }>()
const passed = defineModel<boolean>('passed', { default: false })

const { t } = useI18n()
const position = pickCheckPosition()
const typed = ref('')
const matches = computed(() => sameRecoveryWord(typed.value, props.words[position]))

watchEffect(() => {
  passed.value = matches.value
})
</script>

<template>
  <label class="flex flex-col gap-1.5">
    <span class="text-sm text-muted-foreground">{{ t('settings.identity.recoveryKey.check.prompt') }}</span>
    <span class="flex items-center gap-1 text-xs text-muted-foreground">
      {{ t('settings.identity.recoveryKey.check.wordLabel', { number: position + 1 }) }}
      <Check v-if="matches" class="size-3.5 text-forest-600" aria-hidden="true" />
    </span>
    <Input
      v-model="typed"
      class="font-mono text-sm"
      autocomplete="off"
      autocapitalize="off"
      autocorrect="off"
      spellcheck="false"
    />
  </label>
</template>
