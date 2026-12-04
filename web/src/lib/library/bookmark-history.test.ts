import { describe, it, expect } from 'vitest'
import {
  describeSavedChange,
  isKept,
  type SavedState,
} from './bookmark-history'
import type { Bookmark } from '@/types/library.types'

const t = (key: string, named?: Record<string, unknown>) =>
  named ? `${key} ${JSON.stringify(named)}` : key
const names = (ids: string[]) => ids.join('+')
const state = (
  collectionIds: string[],
  over: Partial<Bookmark> = {},
): SavedState => ({
  bookmark: { id: 'b', name: 'Cafe', ...over } as Bookmark,
  collectionIds,
})
const say = (from: SavedState, to: SavedState, undoing = false) =>
  describeSavedChange(from, to, undoing, t as never, names)

describe('isKept', () => {
  it('keeps a bookmark that is filed or is a frequent', () => {
    expect(isKept(null)).toBe(false)
    expect(isKept(state([]))).toBe(false)
    expect(isKept(state(['c']))).toBe(true)
    expect(isKept(state([], { frequentType: 'home' } as never))).toBe(true)
  })
})

describe('describeSavedChange', () => {
  it('says removed when nothing keeps it', () => {
    expect(say(state(['c']), state([]))).toBe('history.removed {"name":"Cafe"}')
    expect(say(state(['c']), null)).toBe('history.removed {"name":"Cafe"}')
  })

  it('says saved, naming the collection when there is one', () => {
    expect(say(null, state(['a', 'b']))).toBe(
      'history.savedTo {"name":"Cafe","collection":"a+b"}',
    )
    expect(say(null, state([], { frequentType: 'home' } as never))).toBe(
      'history.saved {"name":"Cafe"}',
    )
  })

  it('says put back when undoing a removal', () => {
    expect(say(null, state(['a']), true)).toBe(
      'history.putBackIn {"name":"Cafe","collection":"a"}',
    )
    expect(say(null, state([], { frequentType: 'home' } as never), true)).toBe(
      'history.putBack {"name":"Cafe"}',
    )
  })

  it('names what it was added to or removed from', () => {
    expect(say(state(['a']), state(['a', 'b']))).toBe(
      'history.addedTo {"name":"Cafe","collection":"b"}',
    )
    expect(say(state(['a']), state(['a', 'b']), true)).toBe(
      'history.putBackIn {"name":"Cafe","collection":"b"}',
    )
    expect(say(state(['a', 'b']), state(['a']))).toBe(
      'history.removedFrom {"name":"Cafe","collection":"b"}',
    )
  })

  it('says updated when the filing did not change', () => {
    expect(say(state(['a']), state(['a']))).toBe(
      'history.updated {"name":"Cafe"}',
    )
    expect(say(state(['a']), state(['a']), true)).toBe(
      'history.changedBack {"name":"Cafe"}',
    )
  })

  it('falls back to the entity name for a nameless bookmark', () => {
    expect(say(state(['a'], { name: '' }), null)).toBe(
      'history.removed {"name":"library.entities.bookmarks.title.singular"}',
    )
  })
})
