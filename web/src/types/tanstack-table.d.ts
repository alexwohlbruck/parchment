import '@tanstack/vue-table'

export {}

declare module '@tanstack/vue-table' {
  interface ColumnMeta<TData extends RowData, TValue> {
    headerClass?: string
    cellClass?: string
    /**
     * Where the column goes when the table is too narrow and rows become cards.
     * Unset columns become labelled fields; `inline` ones sit beside them unlabelled.
     */
    compact?: 'leading' | 'title' | 'subtitle' | 'trailing' | 'inline' | 'hidden'
  }
}
