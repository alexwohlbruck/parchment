<script setup lang="ts">
import { onMounted, shallowRef } from 'vue'
import { useI18n } from 'vue-i18n'
import AboutDisclosure from '@/components/about/AboutDisclosure.vue'
import type { FlagCredit } from '@/lib/about/flag-credits'
import { fetchFlagCredits } from '@/services/about/flag-credits.service'

const { t } = useI18n()
const credits = shallowRef<FlagCredit[]>([])

onMounted(async () => {
  credits.value = await fetchFlagCredits()
})

const linkClass = 'hover:text-foreground hover:underline underline-offset-2 transition-colors'
</script>

<template>
  <AboutDisclosure
    v-if="credits.length"
    :title="t('attribution.flagCredits')"
    :summary="t('attribution.flagCount', { count: credits.length })"
  >
    <p class="pb-2 text-xs text-muted-foreground">{{ t('attribution.flagsScaled') }}</p>
    <ul class="flex flex-col gap-2">
      <li v-for="credit in credits" :key="credit.key" class="flex flex-col">
        <a :href="credit.source" target="_blank" rel="noopener noreferrer" class="text-sm font-medium hover:underline underline-offset-2">
          {{ credit.title }}
        </a>
        <span class="text-xs text-muted-foreground">
          {{ credit.author }} ·
          <a :href="credit.licenseUrl" target="_blank" rel="noopener noreferrer" :class="linkClass">{{ credit.license }}</a>
        </span>
      </li>
    </ul>
  </AboutDisclosure>
</template>
