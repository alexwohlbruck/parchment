<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { BookOpenIcon, GaugeIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { SettingsSection, SettingsItem } from '@/components/settings'
import AssistantConnector from '@/components/settings/connections/AssistantConnector.vue'
import AccessTokenList from '@/components/auth/AccessTokenList.vue'
import { useServerUrl } from '@/lib/api'
import { DEFAULT_RATE_LIMITS } from '@server/types/rate-limit.types'

const { t } = useI18n()
const serverUrl = useServerUrl()

const docsUrl = computed(() => new URL('/docs', serverUrl.value).toString())
</script>

<template>
  <div class="flex flex-col gap-4">
    <AssistantConnector />

    <AccessTokenList />

    <SettingsSection id="developers" :title="t('settings.connections.developers.title')">
      <SettingsItem
        :title="t('settings.connections.developers.docs.title')"
        :description="t('settings.connections.developers.docs.description')"
        :icon="BookOpenIcon"
      >
        <Button variant="outline" size="sm" as="a" :href="docsUrl" target="_blank" rel="noopener">
          {{ t('settings.connections.developers.docs.action') }}
        </Button>
      </SettingsItem>
      <SettingsItem
        :title="t('settings.connections.developers.limits.title')"
        :description="t('settings.connections.developers.limits.description', { count: DEFAULT_RATE_LIMITS.api })"
        :icon="GaugeIcon"
      />
    </SettingsSection>
  </div>
</template>
