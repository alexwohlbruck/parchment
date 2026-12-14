import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import { useAuthStore } from '@/stores/auth.store'
import * as moderationService from '@/services/moderation/moderation.service'
import type { ReportReason, UserBlock } from '@/types/moderation.types'
import type { ReportTarget } from '@/lib/moderation/report-target'
import { contentKey } from '@server/lib/moderation/author-key'
import type { AccountScope } from '@/types/account-scope.types'
import type { Serialized } from '@server/types/wire.types'

/** Authors the user has blocked and content they reported, so it can be hidden without a refetch. */
export const useBlocksStore = defineStore('blocks', () => {
  const blocks = ref<Serialized<UserBlock>[]>([])
  const reportedKeys = ref<ReadonlySet<string>>(new Set())
  const loaded = ref(false)

  const blockedKeys = computed(() => new Set(blocks.value.map((b) => b.authorKey)))

  async function load() {
    const fetched = await moderationService.fetchBlocks()
    blocks.value = fetched.blocks
    reportedKeys.value = new Set([...reportedKeys.value, ...fetched.reported])
    loaded.value = true
  }

  async function report(target: ReportTarget, reason: ReportReason, details?: string) {
    await moderationService.sendReport(target, reason, details)
    reportedKeys.value = new Set([...reportedKeys.value, contentKey(target.contentType, target.contentId)])
  }

  function isReported(key: string) {
    return reportedKeys.value.has(key)
  }

  /** Blocked author, or reported by this user. */
  function isHidden(target: Pick<ReportTarget, 'contentType' | 'contentId' | 'authorKey'>) {
    return isBlocked(target.authorKey) || isReported(contentKey(target.contentType, target.contentId))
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
    reportedKeys.value = new Set()
    loaded.value = false
  }

  return { blocks, blockedKeys, reportedKeys, load, ensureLoaded, block, unblock, report, isBlocked, isReported, isHidden, clear }
})

export const blocksAccountScope: AccountScope = {
  storeId: useBlocksStore.$id,
  clear: () => useBlocksStore().clear(),
}
