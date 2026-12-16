<script setup lang="ts">
import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { CheckIcon, CopyIcon, LinkIcon, MessageCircleQuestionIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import { SettingsSection, SettingsItem } from '@/components/settings'
import { useServerUrl } from '@/lib/api'
import { useClipboard } from '@/composables/useClipboard'
import { useAuthService } from '@/services/auth/auth.service'
import { useAskPreferencesStore } from '@/stores/preferences/ask-preferences.store'
import { useAskSettingsService } from '@/services/ask/ask-settings.service'
import { PermissionId } from '@/types/auth.types'

const { t } = useI18n()
const serverUrl = useServerUrl()
const { copy, copied } = useClipboard()
const authService = useAuthService()
const askPreferences = useAskPreferencesStore()
const askSettings = useAskSettingsService()

const connectorUrl = computed(() => new URL('/mcp', serverUrl.value).toString())
const hasAsk = computed(() => authService.hasPermission(PermissionId.PREMIUM_ASK))
const askOn = computed(() => askPreferences.preferences.enabled)
</script>

<template>
  <SettingsSection
    id="assistants"
    :title="t('settings.connections.assistants.title')"
    :description="t('settings.connections.assistants.description')"
  >
    <SettingsItem
      :title="t('settings.connections.assistants.url.title')"
      :description="connectorUrl"
      :icon="LinkIcon"
    >
      <Button
        variant="outline"
        size="sm"
        :icon="copied ? CheckIcon : CopyIcon"
        @click="copy(connectorUrl, t('settings.connections.assistants.url.copied'))"
      >
        {{ t('settings.auth.tokens.dialog.copy') }}
      </Button>
    </SettingsItem>

    <SettingsItem
      v-if="!hasAsk"
      :title="t('settings.connections.assistants.needsPremium.title')"
      :description="t('settings.connections.assistants.needsPremium.description')"
      :icon="MessageCircleQuestionIcon"
    />
    <SettingsItem
      v-else-if="!askOn"
      :title="t('settings.connections.assistants.askOff.title')"
      :description="t('settings.connections.assistants.askOff.description')"
      :icon="MessageCircleQuestionIcon"
    >
      <Button variant="outline" size="sm" @click="askSettings.update({ enabled: true })">
        {{ t('settings.connections.assistants.askOff.action') }}
      </Button>
    </SettingsItem>
  </SettingsSection>
</template>
