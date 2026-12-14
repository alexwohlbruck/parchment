<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useRouter } from 'vue-router'
import { SettingsSection } from '@/components/settings'
import { Button } from '@/components/ui/button'
import { Dialog, DialogContent } from '@/components/ui/dialog'
import StepUpVerify from './StepUpVerify.vue'
import { useAppService } from '@/services/app.service'
import { useAuthService } from '@/services/auth/auth.service'
import { beginDeletionStepUp } from '@/services/auth/account-deletion.service'
import { errorMessage, type StepUpProof } from '@/services/auth/step-up.service'
import { toast } from '@/lib/toast'

const { t } = useI18n()
const router = useRouter()
const appService = useAppService()
const authService = useAuthService()

const verifying = ref(false)

async function start() {
  const confirmed = await appService.confirm({
    title: t('settings.account.deleteAccount.confirmTitle'),
    description: t('settings.account.deleteAccount.confirmDescription'),
    continueText: t('settings.account.deleteAccount.confirmAction'),
    destructive: true,
  })
  if (confirmed) verifying.value = true
}

async function submit(proof: StepUpProof): Promise<string | null> {
  try {
    await authService.deleteAccount(proof)
  } catch (err) {
    const status = (err as { response?: { status?: number } })?.response?.status
    if (status === 401) return t('settings.account.deleteAccount.verifyFailed')
    if (status === 409) return t('settings.account.deleteAccount.lastAdmin')
    return errorMessage(err, t('settings.account.deleteAccount.failed'))
  }
  verifying.value = false
  toast.success(t('settings.account.deleteAccount.deleted'))
  await router.replace('/')
  return null
}
</script>

<template>
  <SettingsSection id="delete-account">
    <Button variant="outline" class="self-start text-destructive" @click="start">
      {{ t('settings.account.deleteAccount.title') }}
    </Button>
  </SettingsSection>

  <Dialog v-model:open="verifying">
    <DialogContent class="sm:max-w-md">
      <StepUpVerify
        :begin="beginDeletionStepUp"
        :submit="submit"
        :title="t('settings.account.deleteAccount.verifyTitle')"
        :passkey-description="t('settings.account.deleteAccount.verifyPasskeyDescription')"
        :email-description="t('settings.account.deleteAccount.verifyEmailDescription')"
        :use-passkey-label="t('settings.account.deleteAccount.usePasskey')"
        :email-instead-label="t('settings.account.deleteAccount.emailInstead')"
        :action-label="t('settings.account.deleteAccount.confirmAction')"
        :failed-message="t('settings.account.deleteAccount.failed')"
      />
    </DialogContent>
  </Dialog>
</template>
