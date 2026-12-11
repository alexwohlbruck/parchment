<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { storeToRefs } from 'pinia'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import FriendList from '@/components/friends/FriendList.vue'
import FriendInvitations from '@/components/friends/FriendInvitations.vue'
import AddFriendDialog from '@/components/friends/AddFriendDialog.vue'
import RecoveryWordsDialog from '@/components/identity/RecoveryWordsDialog.vue'
import VehicleList from '@/components/vehicles/VehicleList.vue'
import DeviceList from '@/components/devices/DeviceList.vue'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { Button } from '@/components/ui/button'
import { UserPlusIcon } from 'lucide-vue-next'
import PanelLayout from '@/components/sheet/layouts/PanelLayout.vue'
import { useAuthService } from '@/services/auth/auth.service'
import { PermissionId } from '@/types/auth.types'
import UpgradeBanner from '@/components/subscription/UpgradeBanner.vue'

const authService = useAuthService()
const canAccessFriends = computed(() => authService.hasPermission(PermissionId.SOCIAL_READ))

const friendsStore = useFriendsStore()
const identityStore = useIdentityStore()

const { isSetupComplete, needsImport, needsSetup } = storeToRefs(identityStore)
const { pendingIncomingCount } = storeToRefs(friendsStore)

const showAddFriendDialog = ref(false)
const showRecoveryWordsDialog = ref(false)
const recoveryDialogMode = ref<'setup' | 'import'>('setup')

const activeTab = ref('friends')

onMounted(async () => {
  await identityStore.initialize()

  if (needsImport.value) {
    recoveryDialogMode.value = 'import'
    showRecoveryWordsDialog.value = true
  } else if (needsSetup.value) {
    recoveryDialogMode.value = 'setup'
    showRecoveryWordsDialog.value = true
  } else if (isSetupComplete.value) {
    await friendsStore.loadAll()
  }
})

function handleSetupComplete() {
  friendsStore.loadAll()
}

function openIdentityDialog() {
  recoveryDialogMode.value = needsImport.value ? 'import' : 'setup'
  showRecoveryWordsDialog.value = true
}

function handleAddFriend() {
  if (!isSetupComplete.value) {
    openIdentityDialog()
  } else {
    showAddFriendDialog.value = true
  }
}

function handleSetupIdentity() {
  openIdentityDialog()
}
</script>

<template>
  <PanelLayout>
    <h1 class="text-2xl font-semibold mb-3">{{ $t('lookout.title') }}</h1>

    <Tabs v-model="activeTab" class="flex-1 flex flex-col">
      <div class="-mx-3 px-3 flex items-end border-b" style="width: calc(100% + 1.5rem)">
        <TabsList variant="linear" class="border-b-0">
          <TabsTrigger value="friends" variant="linear">
            {{ $t('lookout.tabs.friends') }}
          </TabsTrigger>
          <TabsTrigger v-if="canAccessFriends" value="devices" variant="linear">
            {{ $t('lookout.tabs.devices') }}
          </TabsTrigger>
          <TabsTrigger value="trackers" variant="linear">
            {{ $t('lookout.tabs.trackers') }}
          </TabsTrigger>
          <TabsTrigger value="invitations" variant="linear" :count="pendingIncomingCount || null">
            {{ $t('lookout.tabs.invitations') }}
          </TabsTrigger>
        </TabsList>
        <div v-if="activeTab === 'friends' && canAccessFriends" class="flex items-center ml-auto pb-1">
          <Button variant="ghost" size="icon" class="size-7" :aria-label="$t('friends.addFriend')" @click="handleAddFriend">
            <UserPlusIcon class="size-4" />
          </Button>
        </div>
      </div>

      <TabsContent value="friends" class="flex-1 pt-1.5">
        <template v-if="canAccessFriends">
          <FriendList
            @add-friend="handleAddFriend"
            @setup-identity="handleSetupIdentity"
          />
        </template>
        <UpgradeBanner v-else feature="friends" required-tier="basic" />
      </TabsContent>

      <TabsContent v-if="canAccessFriends" value="devices" class="flex-1 pt-1.5">
        <DeviceList />
      </TabsContent>

      <TabsContent value="trackers" class="flex-1 pt-1.5">
        <VehicleList />
      </TabsContent>

      <TabsContent value="invitations" class="flex-1 pt-3">
        <template v-if="canAccessFriends">
          <FriendInvitations />
        </template>
        <UpgradeBanner v-else feature="friends" required-tier="basic" />
      </TabsContent>
    </Tabs>

    <!-- Dialogs -->
    <AddFriendDialog v-model:open="showAddFriendDialog" />
    <RecoveryWordsDialog
      v-model:open="showRecoveryWordsDialog"
      :mode="recoveryDialogMode"
      @complete="handleSetupComplete"
    />
  </PanelLayout>
</template>
