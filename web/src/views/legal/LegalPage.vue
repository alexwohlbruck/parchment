<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import LegalDocument from '@/components/legal/LegalDocument.vue'
import privacy from '../../../../docs/native/store/privacy-policy.md?raw'
import terms from '../../../../docs/native/store/terms-of-service.md?raw'
import deleteAccount from '../../../../docs/native/store/delete-account.md?raw'

const props = defineProps<{ doc: 'privacy' | 'terms' | 'delete-account' }>()

const { t } = useI18n()
const SOURCES = { privacy, terms, 'delete-account': deleteAccount }
const isDraft = props.doc !== 'delete-account'
</script>

<template>
  <div class="h-full overflow-y-auto bg-background">
    <main class="mx-auto flex max-w-2xl flex-col gap-6 px-4 py-10 sm:px-6">
      <div class="flex items-center gap-3">
        <img src="@/assets/parchment.svg" alt="Parchment" class="size-8 dark:invert" />
        <span v-if="isDraft" class="rounded-full bg-muted px-2.5 py-0.5 text-xs text-muted-foreground">
          {{ t('legal.draft') }}
        </span>
      </div>
      <LegalDocument :source="SOURCES[props.doc]" />
    </main>
  </div>
</template>
