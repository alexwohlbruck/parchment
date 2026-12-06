<script setup lang="ts" generic="TData, TValue">
import { computed, nextTick, ref, watch } from 'vue'
import { useElementSize, useResizeObserver } from '@vueuse/core'
import type { Cell, CellContext, ColumnDef, ColumnMeta } from '@tanstack/vue-table'
import {
  FlexRender,
  getCoreRowModel,
  getPaginationRowModel,
  useVueTable,
} from '@tanstack/vue-table'
import {
  Table,
  TableBody,
  TableCell,
  TableHead,
  TableHeader,
  TableRow,
} from '@/components/ui/table'
import { Button } from '@/components/ui/button'
import {
  ChevronLeftIcon,
  ChevronRightIcon,
  ChevronsLeftIcon,
  ChevronsRightIcon,
} from 'lucide-vue-next'
import { Caption } from '@/components/ui/typography'
import { useI18n } from 'vue-i18n'

const { t } = useI18n()

const props = withDefaults(
  defineProps<{
    columns: ColumnDef<TData, TValue>[]
    data: TData[]
    onRowClick?: (row: TData) => void
    pageSize?: number
    // Server-side pagination: parent owns page state
    totalItems?: number
    currentPage?: number
  }>(),
  {
    pageSize: 0,
    totalItems: undefined,
    currentPage: undefined,
  },
)

const emit = defineEmits<{
  'update:page': [page: number]
}>()

const paginated = computed(() => props.pageSize > 0)
const isServerSide = computed(
  () => props.totalItems !== undefined && props.currentPage !== undefined,
)

const table = useVueTable({
  get data() {
    return props.data
  },
  get columns() {
    return props.columns
  },
  getCoreRowModel: getCoreRowModel(),
  ...(paginated.value && !isServerSide.value
    ? { getPaginationRowModel: getPaginationRowModel() }
    : {}),
  ...(paginated.value
    ? {
        initialState: {
          pagination: { pageIndex: 0, pageSize: props.pageSize },
        },
      }
    : {}),
  ...(isServerSide.value
    ? {
        manualPagination: true,
        get pageCount() {
          return Math.ceil((props.totalItems ?? 0) / props.pageSize)
        },
      }
    : {}),
})

// Sync server-side page from parent
watch(
  () => props.currentPage,
  (page) => {
    if (page !== undefined) {
      table.setPageIndex(page - 1)
    }
  },
)

const totalPages = computed(() => table.getPageCount())
const currentPageIndex = computed(() => table.getState().pagination.pageIndex)

function goToPage(page: number) {
  if (isServerSide.value) {
    emit('update:page', page + 1)
  } else {
    table.setPageIndex(page)
  }
}

function handleRowClick(row: TData) {
  props.onRowClick?.(row)
}

const root = ref<HTMLElement>()
const tableWrapper = ref<InstanceType<typeof Table>>()
const { width } = useElementSize(root, undefined, { box: 'border-box' })
const requiredWidth = ref(0)
const compact = computed(() => requiredWidth.value > width.value)

function measure() {
  const el = tableWrapper.value?.$el as HTMLElement | undefined
  if (!el) return
  const overflows = el.scrollWidth > el.clientWidth
  requiredWidth.value = overflows ? el.scrollWidth + el.offsetWidth - el.clientWidth : 0
}

useResizeObserver(() => tableWrapper.value?.$el, measure)

watch(
  () => [props.data, props.columns],
  async () => {
    requiredWidth.value = 0
    await nextTick()
    measure()
  },
)

type CompactSlot = NonNullable<ColumnMeta<TData, TValue>['compact']> | 'field'
type RowCell = Cell<TData, unknown>

const slotOf = (cell: RowCell): CompactSlot => cell.column.columnDef.meta?.compact ?? 'field'

const compactRenderer = (cell: RowCell) =>
  cell.column.columnDef.meta?.compactCell ?? cell.column.columnDef.cell

const isBlank = (cell: RowCell) => {
  const { compactCell } = cell.column.columnDef.meta ?? {}
  if (!compactCell) return false
  const value = compactCell(cell.getContext() as CellContext<TData, TValue>)
  return value === null || value === undefined || value === ''
}

const headersByColumn = computed(
  () => new Map(table.getFlatHeaders().map(header => [header.column.id, header])),
)

function fieldLabel(cell: RowCell) {
  const header = headersByColumn.value.get(cell.column.id)
  return slotOf(cell) === 'field' && header?.column.columnDef.header ? header : undefined
}

const compactRows = computed(() =>
  table.getRowModel().rows.map(row => {
    const cells = row.getVisibleCells().filter(cell => !isBlank(cell))
    const inSlot = (...slots: CompactSlot[]) => cells.filter(cell => slots.includes(slotOf(cell)))
    return {
      row,
      leading: inSlot('leading'),
      title: inSlot('title'),
      aside: inSlot('aside'),
      subtitle: inSlot('subtitle'),
      details: inSlot('field', 'inline'),
      trailing: inSlot('trailing'),
    }
  }),
)
</script>

<template>
  <div ref="root" class="flex flex-col gap-2">
    <ul v-if="compact" class="divide-y rounded-lg border">
      <li
        v-for="item in compactRows"
        :key="item.row.id"
        class="flex items-center gap-3 px-3 py-2.5"
        :class="{ 'cursor-pointer transition-colors hover:bg-muted/50 active:bg-muted/50': onRowClick }"
        @click="handleRowClick(item.row.original)"
      >
        <div v-for="cell in item.leading" :key="cell.id" class="shrink-0 *:size-8">
          <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
        </div>

        <div class="flex min-w-0 flex-1 flex-col gap-0.5">
          <div class="flex items-baseline gap-2">
            <div
              v-for="cell in item.title"
              :key="cell.id"
              class="min-w-0 flex-1 truncate text-sm font-semibold leading-snug"
            >
              <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
            </div>
            <div
              v-for="cell in item.aside"
              :key="cell.id"
              class="shrink-0 text-xs text-muted-foreground"
            >
              <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
            </div>
          </div>

          <div
            v-for="cell in item.subtitle"
            :key="cell.id"
            class="text-xs leading-snug text-muted-foreground [overflow-wrap:anywhere]"
          >
            <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
          </div>

          <!-- Each item leads with a dot; the -ml-3 clips it off whichever item starts a line -->
          <div v-if="item.details.length" class="overflow-hidden text-xs leading-snug text-muted-foreground">
            <div class="-ml-3 flex flex-wrap items-center">
              <span v-for="cell in item.details" :key="cell.id" class="inline-flex items-center">
                <span aria-hidden="true" class="w-3 text-center">·</span>
                <span v-if="fieldLabel(cell)" class="mr-1">
                  <FlexRender
                    :render="fieldLabel(cell)!.column.columnDef.header"
                    :props="fieldLabel(cell)!.getContext()"
                  />
                </span>
                <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
              </span>
            </div>
          </div>
        </div>

        <div v-for="cell in item.trailing" :key="cell.id" class="-mr-1.5 shrink-0" @click.stop>
          <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
        </div>
      </li>
      <li v-if="!compactRows.length" class="flex h-24 items-center justify-center text-sm text-muted-foreground">
        No items.
      </li>
    </ul>

    <div v-else class="border rounded-md overflow-y-auto">
      <Table ref="tableWrapper">
        <TableHeader>
          <TableRow
            v-for="headerGroup in table.getHeaderGroups()"
            :key="headerGroup.id"
          >
            <!-- TODO: Remove any type -->
            <TableHead
              v-for="header in headerGroup.headers"
              :key="header.id"
              :class="header.column.columnDef.meta?.headerClass"
            >
              <FlexRender
                v-if="!header.isPlaceholder"
                :render="header.column.columnDef.header"
                :props="header.getContext()"
              />
            </TableHead>
          </TableRow>
        </TableHeader>
        <TableBody>
          <template v-if="table.getRowModel().rows?.length">
            <TableRow
              v-for="row in table.getRowModel().rows"
              :key="row.id"
              :data-state="row.getIsSelected() ? 'selected' : undefined"
              :class="{ 'cursor-pointer hover:bg-muted/50': onRowClick }"
              @click="handleRowClick(row.original)"
            >
              <!-- TODO: Remove any type -->
              <TableCell
                v-for="cell in row.getVisibleCells()"
                :key="cell.id"
                :class="cell.column.columnDef.meta?.cellClass"
              >
                <FlexRender
                  :render="cell.column.columnDef.cell"
                  :props="cell.getContext()"
                />
              </TableCell>
            </TableRow>
          </template>
          <template v-else>
            <TableRow>
              <TableCell :colSpan="columns.length" class="h-24 text-center">
                <!-- TODO: i18n -->
                No items.
              </TableCell>
            </TableRow>
          </template>
        </TableBody>
      </Table>
    </div>

    <!-- Pagination controls -->
    <div
      v-if="paginated && totalPages > 1"
      class="flex items-center justify-between px-1"
    >
      <Caption class="text-muted-foreground">
        {{ t('general.pagination.page', { page: currentPageIndex + 1, total: totalPages }) }}
      </Caption>
      <div class="flex items-center gap-1">
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanPreviousPage()"
          :label="t('general.pagination.first')"
          @click="goToPage(0)"
        >
          <ChevronsLeftIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanPreviousPage()"
          :label="t('general.pagination.previous')"
          @click="goToPage(currentPageIndex - 1)"
        >
          <ChevronLeftIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanNextPage()"
          :label="t('general.pagination.next')"
          @click="goToPage(currentPageIndex + 1)"
        >
          <ChevronRightIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanNextPage()"
          :label="t('general.pagination.last')"
          @click="goToPage(totalPages - 1)"
        >
          <ChevronsRightIcon class="size-4" />
        </Button>
      </div>
    </div>
  </div>
</template>
