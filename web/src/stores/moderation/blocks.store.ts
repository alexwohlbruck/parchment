import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { useAuthStore } from '@/stores/auth.store'
import * as moderationService from '@/services/moderation/moderation.service'
import type { UserBlock } from '@/types/moderation.types'
import type { AccountScope } from '@/types/account-scope.types'
import type { Serialized } from '@server/types/wire.types'

/** Authors the user has blocked, so their content can be hidden without a refetch. */
export const useBlocksStore = defineStore('blocks', () => {
  const blocks = ref<Serialized<UserBlock>[]>([])
  const loaded = ref(false)

  const blockedKeys = computed(() => new Set(blocks.value.map((b) => b.authorKey)))

  async function load() {
    blocks.value = await moderationService.fetchBlocks()
    loaded.value = true
  }

  async function ensureLoaded() {
    if (loaded.value || !useAuthStore().me) return
    loaded.value = true
    await load().catch(() => (loaded.value = false))
  }

  async function block(authorKey: string, label: string) {
    const created = await moderationService.createBlock(authorKey, label)
    blocks.value = [created, ...blocks.value.filter((b) => b.authorKey !== authorKey)]
  }

  async function unblock(id: string) {
    await moderationService.deleteBlock(id)
    blocks.value = blocks.value.filter((b) => b.id !== id)
  }

  function isBlocked(authorKey: string | null | undefined) {
    return !!authorKey && blockedKeys.value.has(authorKey)
  }

  function clear() {
    blocks.value = []
    loaded.value = false
  }

  return { blocks, blockedKeys, load, ensureLoaded, block, unblock, isBlocked, clear }
})

export const blocksAccountScope: AccountScope = {
  storeId: useBlocksStore.$id,
  clear: () => useBlocksStore().clear(),
}
