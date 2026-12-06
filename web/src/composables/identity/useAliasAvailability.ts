import { computed, ref, toValue, watch, type MaybeRefOrGetter, type Ref } from 'vue'
import { until, useDebounceFn } from '@vueuse/core'
import { isValidAlias } from '@/lib/identity/handle'
import { useUserService } from '@/services/auth/user.service'

export type AliasStatus = 'checking' | 'available' | 'taken' | null

/** Checks, as the user types, whether `alias` is free. Their own alias, `current`, always is. */
export function useAliasAvailability(alias: Ref<string>, current: MaybeRefOrGetter<string>) {
  const userService = useUserService()
  const checking = ref(false)
  const available = ref<boolean | null>(null)
  const valid = computed(() => isValidAlias(alias.value))

  const check = useDebounceFn(async (value: string) => {
    try {
      const free = await userService.checkAliasAvailability(value)
      if (alias.value === value) available.value = free
    } catch {
      available.value = null
    } finally {
      if (alias.value === value) checking.value = false
    }
  }, 400)

  watch(alias, value => {
    available.value = null
    if (value === toValue(current)) {
      available.value = true
      checking.value = false
    } else if (isValidAlias(value)) {
      checking.value = true
      void check(value)
    } else {
      checking.value = false
    }
  })

  const status = computed<AliasStatus>(() => {
    if (checking.value) return 'checking'
    if (available.value === true && valid.value) return 'available'
    if (available.value === false) return 'taken'
    return null
  })

  /** Resolves once any check in flight has answered. */
  const settled = () => until(checking).toBe(false)

  return { valid, available, checking, status, settled }
}
