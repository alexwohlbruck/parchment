<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import RecoveryWordCheck from './RecoveryWordCheck.vue'

withDefaults(
  defineProps<{
    words: string[] | null
    /** Whether to offer the check at all. */
    canCheck?: boolean
  }>(),
  { canCheck: true },
)
const checking = defineModel<boolean>('checking', { default: false })
const passed = defineModel<boolean>('passed', { default: false })

const { t } = useI18n()

function showWords() {
  checking.value = false
  passed.value = false
}
</script>

<template>
  <div class="flex flex-col gap-4">
    <template v-if="checking && words">
      <RecoveryWordCheck v-model:passed="passed" :words="words" />
      <button type="button" class="self-start text-sm text-muted-foreground hover:text-foreground" @click="showWords">
        {{ t('settings.identity.recoveryKey.check.showAgain') }}
      </button>
    </template>
    <template v-else>
      <slot />
      <button
        v-if="canCheck"
        type="button"
        class="self-start text-sm text-muted-foreground hover:text-foreground disabled:pointer-events-none disabled:opacity-50"
        :disabled="!words"
        @click="checking = true"
      >
        {{ t('settings.identity.recoveryKey.check.start') }}
      </button>
    </template>
  </div>
</template>
