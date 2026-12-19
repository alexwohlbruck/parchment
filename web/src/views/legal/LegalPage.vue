<script setup lang="ts">
import LegalDocument from '@/components/legal/LegalDocument.vue'
import privacy from '../../../../docs/native/store/privacy-policy.md?raw'
import terms from '../../../../docs/native/store/terms-of-service.md?raw'
import deleteAccount from '../../../../docs/native/store/delete-account.md?raw'

const props = defineProps<{ doc: 'privacy' | 'terms' | 'delete-account' }>()

const SOURCES = { privacy, terms, 'delete-account': deleteAccount }
</script>

<template>
  <div class="h-full overflow-y-auto bg-background">
    <main class="mx-auto flex max-w-2xl flex-col gap-6 px-4 py-10 sm:px-6">
      <img src="@/assets/parchment.svg" alt="Parchment" class="size-8 dark:invert" />
      <LegalDocument :source="SOURCES[props.doc]" />
    </main>
  </div>
</template>
