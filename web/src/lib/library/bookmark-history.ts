import type { Translate } from '@/lib/i18n/translate.types'
import type { Bookmark } from '@/types/library.types'

/** A bookmark as undo puts it back: its row and where it is filed. */
export type SavedState = { bookmark: Bookmark; collectionIds: string[] } | null

/** The server keeps a bookmark only while it is filed somewhere or is a frequent. */
export function isKept(state: SavedState): state is NonNullable<SavedState> {
  return (
    !!state && (state.collectionIds.length > 0 || !!state.bookmark.frequentType)
  )
}

/** A change from one state to another, in words: "Added X to Coffee". */
export function describeSavedChange(
  from: SavedState,
  to: SavedState,
  undoing: boolean,
  t: Translate,
  collectionNames: (ids: string[]) => string,
): string {
  const name =
    (to ?? from)?.bookmark.name ||
    t('library.entities.bookmarks.title.singular')
  if (!isKept(to)) return t('history.removed', { name })
  const added = to.collectionIds.filter(id => !from?.collectionIds.includes(id))
  const removed = (from?.collectionIds ?? []).filter(
    id => !to.collectionIds.includes(id),
  )
  if (!isKept(from)) {
    if (undoing) {
      return added.length
        ? t('history.putBackIn', { name, collection: collectionNames(added) })
        : t('history.putBack', { name })
    }
    return added.length
      ? t('history.savedTo', { name, collection: collectionNames(added) })
      : t('history.saved', { name })
  }
  if (added.length) {
    return t(undoing ? 'history.putBackIn' : 'history.addedTo', {
      name,
      collection: collectionNames(added),
    })
  }
  if (removed.length) {
    return t('history.removedFrom', {
      name,
      collection: collectionNames(removed),
    })
  }
  return t(undoing ? 'history.changedBack' : 'history.updated', { name })
}
