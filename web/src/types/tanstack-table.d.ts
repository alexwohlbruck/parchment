import '@tanstack/vue-table'

export {}

declare module '@tanstack/vue-table' {
  interface ColumnMeta<TData extends RowData, TValue> {
    headerClass?: string
    cellClass?: string
  }
}
