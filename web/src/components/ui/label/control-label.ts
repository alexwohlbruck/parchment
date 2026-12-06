import { inject, onBeforeUnmount, provide, useId, type InjectionKey } from 'vue'

interface ControlLabel {
  claim(): string | undefined
  release(id: string): void
}

const controlLabelKey: InjectionKey<ControlLabel> = Symbol('control-label')

/**
 * Lets a label point at a control rendered somewhere in its slot. The first
 * form control below that calls `useLabelledControlId` gets the id.
 */
export function provideControlLabel(): string {
  const id = useId()
  let claimed = false
  provide(controlLabelKey, {
    claim() {
      if (claimed) return undefined
      claimed = true
      return id
    },
    release(released) {
      if (released === id) claimed = false
    },
  })
  return id
}

export function useLabelledControlId(): string | undefined {
  const label = inject(controlLabelKey, null)
  const id = label?.claim()
  if (id) onBeforeUnmount(() => label?.release(id))
  return id
}
