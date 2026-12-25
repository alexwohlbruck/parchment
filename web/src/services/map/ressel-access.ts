import { computed, watch } from 'vue'
import { askForRessel, keptBuild, resselOffered } from '@/lib/map/ressel/load-ressel'
import { forgetRessel } from '@/services/offline/ressel-module.service'
import { PermissionId } from '@/types/auth.types'

/**
 * Whether the experimental Ressel engine may be used: the account needs its
 * permission and the server needs a module. Without the permission nothing is asked for,
 * and a module kept for saved areas goes.
 */
export function useResselAccess(hasPermission: (permission: PermissionId) => boolean) {
  const permitted = computed(() => hasPermission(PermissionId.MAP_RESSEL_ENGINE))
  watch(permitted, isPermitted => {
    if (isPermitted) void askForRessel()
  }, { immediate: true })
  const canUse = computed(() => permitted.value && resselOffered.value)
  watch(canUse, isUsable => {
    if (!isUsable && keptBuild()) void forgetRessel()
  }, { immediate: true })
  return canUse
}
