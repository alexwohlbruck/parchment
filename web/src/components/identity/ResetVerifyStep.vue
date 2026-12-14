<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { beginResetStepUp } from '@/services/identity/identity-reset.service'
import type { StepUpProof } from '@/services/auth/step-up.service'
import { useIdentityStore } from '@/stores/identity/identity.store'
import StepUpVerify from '@/components/auth/StepUpVerify.vue'

const emit = defineEmits<{ reset: [] }>()

const { t } = useI18n()
const identityStore = useIdentityStore()

async function submit(proof: StepUpProof) {
  const result = await identityStore.resetIdentity(proof)
  if (result.success) {
    emit('reset')
    return null
  }
  return result.error ?? t('settings.identity.recoveryKey.reset.verifyFailed')
}
</script>

<template>
  <StepUpVerify
    :begin="beginResetStepUp"
    :submit="submit"
    :title="t('settings.identity.recoveryKey.reset.verifyTitle')"
    :passkey-description="t('settings.identity.recoveryKey.reset.verifyPasskeyDescription')"
    :email-description="t('settings.identity.recoveryKey.reset.verifyEmailDescription')"
    :use-passkey-label="t('settings.identity.recoveryKey.reset.usePasskey')"
    :email-instead-label="t('settings.identity.recoveryKey.reset.emailInstead')"
    :action-label="t('settings.identity.recoveryKey.reset.eraseAction')"
    :failed-message="t('settings.identity.recoveryKey.reset.failedFallback')"
  />
</template>
