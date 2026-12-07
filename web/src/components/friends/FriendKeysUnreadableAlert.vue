<script setup lang="ts">
import { ref, watch } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { ShieldAlertIcon } from 'lucide-vue-next'
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert'
import { Button } from '@/components/ui/button'
import { useAppService } from '@/services/app.service'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useFriendKeyPinsStore } from '@/stores/friends/friend-key-pins.store'
import { useIdentityStore } from '@/stores/identity/identity.store'

const { t } = useI18n()
const appService = useAppService()
const friendsStore = useFriendsStore()
const pinsStore = useFriendKeyPinsStore()
const { isStoreUnreadable } = storeToRefs(pinsStore)
const { signingPublicKey } = storeToRefs(useIdentityStore())

const isBusy = ref(false)

async function run(task: () => Promise<void>) {
  isBusy.value = true
  try {
    await task()
  } finally {
    isBusy.value = false
  }
}

const retry = () => run(() => pinsStore.recheck(friendsStore.friends))

watch(signingPublicKey, () => {
  if (isStoreUnreadable.value) void retry()
})

async function startOver() {
  const confirmed = await appService.confirm({
    title: t('friends.pins.resetTitle'),
    description: t('friends.pins.resetDescription'),
    continueText: t('friends.pins.reset'),
    cancelText: t('general.cancel'),
    destructive: true,
  })
  if (confirmed) await run(() => pinsStore.resetAll(friendsStore.friends))
}
</script>

<template>
  <Alert v-if="isStoreUnreadable" variant="warning">
    <ShieldAlertIcon />
    <AlertTitle>{{ t('friends.pins.unreadableTitle') }}</AlertTitle>
    <AlertDescription class="space-y-2.5">
      <p>{{ t('friends.pins.unreadableDescription') }}</p>
      <div class="flex gap-2">
        <Button size="sm" :disabled="isBusy" @click="retry">
          {{ t('general.retry') }}
        </Button>
        <Button size="sm" variant="ghost" :disabled="isBusy" @click="startOver">
          {{ t('friends.pins.reset') }}
        </Button>
      </div>
    </AlertDescription>
  </Alert>
</template>
