import type {
  ImportCandidate,
  ImportedPlace,
  ImportStatus,
  ResolvedCandidate,
} from '@server/types/library-import.types'

export type { ImportCandidate, ImportedPlace, ImportStatus, ResolvedCandidate }

/** One saved place as another app exported it. */
export interface ImportEntry extends ImportCandidate {
  note?: string
  /** A dropped pin: a spot on the map rather than a place. */
  pin?: true
}

/** A list from another app, which becomes one collection. */
export interface ImportList {
  key: string
  name: string
  /** Starred places have no list name of their own in the export. */
  kind: 'list' | 'starred' | 'guide'
  entries: ImportEntry[]
}

/** A place the other app keeps as Home, Work or a custom label, which becomes a frequent. */
export interface LabeledEntry extends ImportEntry {
  label: 'home' | 'work' | 'custom'
}

export interface ImportSource {
  lists: ImportList[]
  labeled: LabeledEntry[]
}
