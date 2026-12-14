<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useFriendsStore } from '@/stores/friends/friends.store'
import { useIdentityStore } from '@/stores/identity/identity.store'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { Badge } from '@/components/ui/badge'
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { Check, X, Send, Inbox } from 'lucide-vue-next'
import type { FriendInvitation } from '@/services/friends/friends.service'
import FriendHandleRow from './FriendHandleRow.vue'
import ContentActions from '@/components/moderation/ContentActions.vue'
import { useBlocksStore } from '@/stores/moderation/blocks.store'
import { userTarget } from '@/lib/moderation/report-target'

const { t } = useI18n()

const friendsStore = useFriendsStore()
const identityStore = useIdentityStore()

const { incomingInvitations, outgoingInvitations, isLoading } = storeToRefs(friendsStore)
const { isSetupComplete } = storeToRefs(identityStore)

const blocksStore = useBlocksStore()
const visibleIncoming = computed(() =>
  incomingInvitations.value.filter(inv => !blocksStore.isBlocked(userTarget(inv.fromHandle).authorKey)),
)
const hasIncoming = computed(() => visibleIncoming.value.length > 0)
const hasOutgoing = computed(() => outgoingInvitations.value.length > 0)
const hasAny = computed(() => hasIncoming.value || hasOutgoing.value)

onMounted(() => {
  void blocksStore.ensureLoaded()
  if (isSetupComplete.value) {
    friendsStore.loadInvitations()
  }
})

async function handleAccept(invitation: FriendInvitation) {
  await friendsStore.accept(invitation)
}

async function handleReject(invitation: FriendInvitation) {
  await friendsStore.reject(invitation)
}

async function handleCancel(invitation: FriendInvitation) {
  await friendsStore.cancel(invitation)
}
</script>

<template>
  <div class="flex flex-col gap-3 h-full">
    <!-- No redundant "Invitations" header — the parent tab already
         labels this section. When there ARE incoming, the nested
         tabs below surface counts per side. -->

    <!-- Loading -->
    <div v-if="isLoading" class="flex-1 flex items-center justify-center">
      <Spinner class="h-6 w-6" />
    </div>

    <!-- No Identity -->
    <div
      v-else-if="!isSetupComplete"
      class="flex-1 flex items-center justify-center text-center text-sm text-muted-foreground px-4"
    >
      {{ t('friends.identity.setupInvitations') }}
    </div>

    <!-- Empty State -->
    <div
      v-else-if="!hasAny"
      class="flex-1 flex flex-col items-center justify-center py-6 text-center gap-3"
    >
      <Inbox class="h-10 w-10 text-muted-foreground" />
      <p class="text-sm text-muted-foreground">
        {{ t('friends.invitations.noPending') }}
      </p>
    </div>

    <!-- Invitations -->
    <Tabs v-else defaultValue="incoming" class="w-full">
      <TabsList class="grid w-full grid-cols-2">
        <TabsTrigger value="incoming" class="gap-2">
          <Inbox class="h-4 w-4" />
          {{ t('friends.invitations.incoming') }}
          <Badge v-if="hasIncoming" variant="secondary" class="ml-1">
            {{ visibleIncoming.length }}
          </Badge>
        </TabsTrigger>
        <TabsTrigger value="outgoing" class="gap-2">
          <Send class="h-4 w-4" />
          {{ t('friends.invitations.outgoing') }}
          <Badge v-if="hasOutgoing" variant="secondary" class="ml-1">
            {{ outgoingInvitations.length }}
          </Badge>
        </TabsTrigger>
      </TabsList>

      <TabsContent value="incoming" class="mt-4">
        <div v-if="!hasIncoming" class="text-center text-muted-foreground py-4">
          {{ t('friends.invitations.noIncoming') }}
        </div>
        <div v-else class="flex flex-col gap-2">
          <FriendHandleRow
            v-for="inv in visibleIncoming"
            :key="inv.id"
            :handle="inv.fromHandle"
          >
            <div class="flex items-center gap-2">
              <ContentActions
                :target="userTarget(inv.fromHandle)"
                :report-label="t('moderation.reportUser', { name: inv.fromHandle })"
              />
              <Button
                variant="outline"
                size="sm"
                :label="t('friends.decline')"
                @click="handleReject(inv)"
              >
                <X class="h-4 w-4" />
              </Button>
              <Button
                size="sm"
                @click="handleAccept(inv)"
              >
                <Check class="h-4 w-4 mr-1" />
                {{ t('friends.accept') }}
              </Button>
            </div>
          </FriendHandleRow>
        </div>
      </TabsContent>

      <TabsContent value="outgoing" class="mt-4">
        <div v-if="!hasOutgoing" class="text-center text-muted-foreground py-4">
          {{ t('friends.invitations.noOutgoing') }}
        </div>
        <div v-else class="flex flex-col gap-2">
          <FriendHandleRow
            v-for="inv in outgoingInvitations"
            :key="inv.id"
            :handle="inv.toHandle"
          >
            <Button
              variant="outline"
              size="sm"
              @click="handleCancel(inv)"
            >
              {{ t('friends.cancel') }}
            </Button>
          </FriendHandleRow>
        </div>
      </TabsContent>
    </Tabs>
  </div>
</template>


