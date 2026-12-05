import { computed, ref, toValue, type MaybeRefOrGetter } from 'vue'
import {
  LIBRARY_COMPARATORS,
  nextSort,
  sortItems,
  type Comparator,
  type LibrarySortable,
  type LibrarySortField,
  type SortOrder,
} from '@/lib/library/library-sort'

export function useLibrarySort<T extends LibrarySortable, F extends string = never>(
  items: MaybeRefOrGetter<readonly T[]>,
  extraComparators: Record<F, Comparator<T>> = {} as Record<F, Comparator<T>>,
) {
  type Field = LibrarySortField | F
  const comparators: Record<Field, Comparator<T>> = { ...LIBRARY_COMPARATORS, ...extraComparators }

  const sortBy = ref<Field>('updatedAt')
  const sortOrder = ref<SortOrder>('desc')

  function setSortBy(field: Field) {
    const next = nextSort<Field>({ by: sortBy.value as Field, order: sortOrder.value }, field)
    sortBy.value = next.by
    sortOrder.value = next.order
  }

  const sorted = computed(() =>
    sortItems(toValue(items), comparators[sortBy.value as Field], sortOrder.value),
  )

  return { sortBy, sortOrder, setSortBy, sorted }
}
