import type { Ref } from 'vue'

/**
 * Dismiss-with-celebration helper for modal dialogs. Keeps the dialog open
 * briefly so the user sees the success affordance (green check, "Done", etc.)
 * before the modal animates out.
 *
 * Usage:
 *   const dismiss = useDialogCompletion(isOpen, emit)
 *   // later, on a successful step:
 *   step.value = 'complete'
 *   dismiss()
 *
 * The emitted event name defaults to `complete` — override when a different
 * parent-side hook is expected.
 */
// Relaxed `emit` type — accepts the strict `defineEmits` signature of any
// dialog that declares a `complete` event, without forcing callers to
// upcast. The composable only calls emit with a single event name.
type CompleteEmit = (event: 'complete') => void

export function useDialogCompletion(
  isOpen: Ref<boolean>,
  emit: CompleteEmit,
  options?: { holdMs?: number },
): () => void {
  const holdMs = options?.holdMs ?? 1500
  return () => {
    setTimeout(() => {
      isOpen.value = false
      emit('complete')
    }, holdMs)
  }
}
