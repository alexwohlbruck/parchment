import { tryOnScopeDispose } from '@vueuse/core'
import type { Ref } from 'vue'

/** Keeps a finished dialog open long enough to show its success state, then closes it. */
type CompleteEmit = (event: 'complete') => void

export function useDialogCompletion(
  isOpen: Ref<boolean>,
  emit: CompleteEmit,
  options?: { holdMs?: number },
): () => void {
  const holdMs = options?.holdMs ?? 1500
  let timer: ReturnType<typeof setTimeout> | undefined
  tryOnScopeDispose(() => clearTimeout(timer))
  return () => {
    timer = setTimeout(() => {
      isOpen.value = false
      emit('complete')
    }, holdMs)
  }
}
