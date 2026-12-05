<script setup lang="ts">
import { ref, computed } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { Label } from '@/components/ui/label'
import { Spinner } from '@/components/ui/spinner'
import { Alert, AlertDescription } from '@/components/ui/alert'
import { UserPlus, Search, AlertCircle, Check } from 'lucide-vue-next'
import type { RemoteUserInfo } from '@/services/friends/friends.service'
import { isRemoteHandle } from '@/lib/identity/handle'
import FriendHandleRow from './FriendHandleRow.vue'

const { t } = useI18n()

interface Props {
  open: boolean
}

const props = defineProps<Props>()

const emit = defineEmits<{
  'update:open': [value: boolean]
}>()

const friendsStore = useFriendsStore()
const identityStore = useIdentityStore()

const { domain } = storeToRefs(identityStore)

const handleInput = ref('')
const isSearching = ref(false)
const isSending = ref(false)
const resolvedUser = ref<RemoteUserInfo | null>(null)
const error = ref<string | null>(null)
const success = ref(false)

const isOpen = computed({
  get: () => props.open,
  set: (value) => emit('update:open', value),
})

const placeholder = computed(() => {
  return `username@${domain.value || 'server.com'}`
})

const isValidHandle = computed(() => {
  const parts = handleInput.value.split('@')
  if (parts.length !== 2) return false
  const [alias, domain] = parts
  return alias.length >= 3 && domain.length >= 3
})

async function handleSearch() {
  if (!isValidHandle.value) return

  error.value = null
  resolvedUser.value = null
  isSearching.value = true

  try {
    const user = await friendsStore.resolve(handleInput.value)
    if (user) {
      resolvedUser.value = user
    } else {
      error.value = t('friends.addDialog.userNotFound')
    }
  } catch (e) {
    error.value = t('friends.addDialog.lookupFailed')
  } finally {
    isSearching.value = false
  }
}

async function handleSendInvitation() {
  if (!resolvedUser.value) return

  isSending.value = true
  error.value = null

  try {
    const result = await friendsStore.invite(resolvedUser.value.handle)
    
    if (result.success) {
      success.value = true
      setTimeout(() => {
        isOpen.value = false
        resetForm()
      }, 1500)
    } else {
      error.value = result.error || t('friends.addDialog.sendFailed')
    }
  } finally {
    isSending.value = false
  }
}

function resetForm() {
  handleInput.value = ''
  resolvedUser.value = null
  error.value = null
  success.value = false
}

function handleClose() {
  isOpen.value = false
  resetForm()
}
</script>

<template>
  <Dialog v-model:open="isOpen">
    <DialogContent class="sm:max-w-md">
      <DialogHeader>
        <DialogTitle class="flex items-center gap-2">
          <UserPlus class="h-5 w-5" />
          {{ t('friends.addDialog.title') }}
        </DialogTitle>
        <DialogDescription>
          {{ t('friends.addDialog.description') }}
        </DialogDescription>
      </DialogHeader>

      <div class="flex flex-col gap-4 py-4">
        <!-- Handle Input -->
        <div class="flex flex-col gap-2">
          <Label for="handle">{{ t('friends.addDialog.handleLabel') }}</Label>
          <div class="flex gap-2">
            <Input
              id="handle"
              v-model="handleInput"
              :placeholder="placeholder"
              :disabled="isSearching || success"
              @keyup.enter="handleSearch"
            />
            <Button
              variant="outline"
              :label="t('general.search')"
              :disabled="!isValidHandle || isSearching || success"
              @click="handleSearch"
            >
              <Spinner v-if="isSearching" class="h-4 w-4" />
              <Search v-else class="h-4 w-4" />
            </Button>
          </div>
          <p class="text-xs text-muted-foreground">
            {{ t('friends.addDialog.formatHint') }}
          </p>
        </div>

        <!-- Error -->
        <Alert v-if="error" variant="destructive">
          <AlertCircle class="h-4 w-4" />
          <AlertDescription>{{ error }}</AlertDescription>
        </Alert>

        <!-- Success -->
        <Alert v-if="success" class="border-forest-500 text-forest-600">
          <Check class="h-4 w-4" />
          <AlertDescription>{{ t('friends.addDialog.invitationSent') }}</AlertDescription>
        </Alert>

        <!-- Resolved User Preview -->
        <FriendHandleRow
          v-if="resolvedUser && !success"
          :handle="resolvedUser.handle"
          :external="isRemoteHandle(resolvedUser.handle, domain ?? '')"
        >
          <Button
            :disabled="isSending"
            @click="handleSendInvitation"
          >
            <Spinner v-if="isSending" class="h-4 w-4 mr-2" />
            <UserPlus v-else class="h-4 w-4 mr-2" />
            {{ t('friends.sendInvite') }}
          </Button>
        </FriendHandleRow>
      </div>

      <DialogFooter>
        <Button variant="outline" @click="handleClose">
          {{ success ? t('friends.done') : t('friends.cancel') }}
        </Button>
      </DialogFooter>
    </DialogContent>
  </Dialog>
</template>


