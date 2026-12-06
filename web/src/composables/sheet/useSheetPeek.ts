import { SHEET_PEEK_REGISTER } from '@/lib/sheet/sheet-context'
import { ref, inject, watch, onUnmounted, type Ref } from 'vue'

/**
 * Marks the bottom of a view's "peek" region so the host BottomSheet can size
 * its peek (first) snap point to fit that content — the Apple-Maps effect where
 * the collapsed sheet rests exactly around the header + primary actions.
 *
 * Attach the returned ref to the LAST element that should be visible at peek;
 * the sheet measures from its own top down to that element's bottom, so the
 * chrome bar, padding, and everything above are included automatically:
 *
 * ```vue
 * <script setup>
 * const { peekRef } = useSheetPeek()
 * </script>
 * <template>
 *   <PlaceHeader />
 *   <PlaceActions />
 *   <div ref="peekRef"><PlaceChips /></div>  <!-- peek ends here -->
 *   <PlaceGallery />                          <!-- revealed when expanded -->
 * </template>
 * ```
 *
 * No-op when there is no host sheet (desktop LeftSheet, or any BottomSheet that
 * hasn't opted into `dynamic-peek`) — the inject simply resolves to null.
 *
 * Most views don't need this directly: `<SheetStickyHeader>` registers itself as the
 * peek anchor, which is the common case. Reach for the composable when the peek
 * region isn't the sticky header — e.g. Place, where the collapsed detent fits
 * the title and action buttons but nothing pins.
 */
export function useSheetPeek(): { peekRef: Ref<HTMLElement | null> } {
  const register = inject(SHEET_PEEK_REGISTER, null)
  const peekRef = ref<HTMLElement | null>(null)

  if (register) {
    // Each caller registers under its own identity, so clearing only clears if
    // this caller is the one currently holding the anchor. Views legitimately
    // overlap — a `<SheetStickyHeader peek="false">` above content that anchors the
    // peek itself, or a pushed sub-page over the view it came from — and
    // without this the later mount (or the earlier unmount) wins by accident.
    const owner = Symbol('sheet-peek')
    // Register on mount and whenever the element swaps (v-if regions). The
    // immediate run covers the case where the ref is already populated.
    watch(peekRef, el => register(owner, el), {
      immediate: true,
      flush: 'post',
    })
    onUnmounted(() => register(owner, null))
  }

  return { peekRef }
}
