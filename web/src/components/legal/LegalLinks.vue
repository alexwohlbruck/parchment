<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { AppRoute } from '@/router/app-route'

const { t } = useI18n()

const LINKS = [
  { name: AppRoute.TERMS, label: 'legal.terms' },
  { name: AppRoute.PRIVACY, label: 'legal.privacy' },
] as const
</script>

<template>
  <nav class="flex justify-center gap-4 text-xs text-muted-foreground">
    <RouterLink
      v-for="link in LINKS"
      :key="link.name"
      :to="{ name: link.name }"
      target="_blank"
      class="hover:text-foreground hover:underline underline-offset-2 transition-colors"
    >
      {{ t(link.label) }}
    </RouterLink>
  </nav>
</template>
