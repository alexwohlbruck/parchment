import '@tanstack/vue-table'
import type { CellContext } from '@tanstack/vue-table'

export {}

declare module '@tanstack/vue-table' {
  interface ColumnMeta<TData extends RowData, TValue> {
    headerClass?: string
    cellClass?: string
    /**
     * Where the column goes when the table is too narrow and rows become a list.
     * Unset columns become labelled details; `inline` ones sit beside them unlabelled.
     */
    compact?: 'leading' | 'title' | 'aside' | 'subtitle' | 'trailing' | 'inline' | 'hidden'
    /** Plainer rendering for the list, e.g. text in place of a badge. Blank values are left out. */
    compactCell?: (context: CellContext<TData, TValue>) => unknown
  }
}
