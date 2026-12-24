import { computed, watch } from 'vue'
import { findRessel, resselOffered } from '@/lib/map/ressel/load-ressel'
import { PermissionId } from '@/types/auth.types'

/**
 * Whether the experimental Ressel engine may be used: the account needs its
 * permission and the server needs a module. Without the permission nothing is asked for.
 */
export function useResselAccess(hasPermission: (permission: PermissionId) => boolean) {
  const permitted = computed(() => hasPermission(PermissionId.MAP_RESSEL_ENGINE))
  watch(permitted, isPermitted => {
    if (isPermitted) void findRessel()
  }, { immediate: true })
  return computed(() => permitted.value && resselOffered.value)
}
