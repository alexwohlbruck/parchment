<script setup lang="ts" generic="TData, TValue">
import { computed, nextTick, ref, watch } from 'vue'
import { useElementSize, useResizeObserver } from '@vueuse/core'
import type { Cell, ColumnDef, ColumnMeta } from '@tanstack/vue-table'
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

const headersByColumn = computed(
  () => new Map(table.getFlatHeaders().map(header => [header.column.id, header])),
)

function fieldLabel(cell: RowCell) {
  const header = headersByColumn.value.get(cell.column.id)
  return slotOf(cell) === 'field' && header?.column.columnDef.header ? header : undefined
}

const compactRows = computed(() =>
  table.getRowModel().rows.map(row => {
    const cells = row.getVisibleCells()
    const inSlot = (...slots: CompactSlot[]) => cells.filter(cell => slots.includes(slotOf(cell)))
    return {
      row,
      leading: inSlot('leading'),
      title: inSlot('title'),
      subtitle: inSlot('subtitle'),
      details: inSlot('field', 'inline'),
      trailing: inSlot('trailing'),
    }
  }),
)
</script>

<template>
  <div ref="root" class="flex flex-col gap-2">
    <ul v-if="compact" class="divide-y rounded-md border">
      <li
        v-for="item in compactRows"
        :key="item.row.id"
        class="flex items-start gap-3 px-3 py-3 text-sm"
        :class="{ 'cursor-pointer transition-colors hover:bg-muted/50 active:bg-muted/50': onRowClick }"
        @click="handleRowClick(item.row.original)"
      >
        <div v-for="cell in item.leading" :key="cell.id" class="shrink-0">
          <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
        </div>
        <div class="flex min-w-0 flex-1 flex-col gap-0.5 [overflow-wrap:anywhere]">
          <div v-for="cell in item.title" :key="cell.id" class="font-medium">
            <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
          </div>
          <div v-for="cell in item.subtitle" :key="cell.id" class="text-muted-foreground empty:hidden">
            <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
          </div>
          <!-- Each item leads with a dot; the -ml-4 clips it off whichever item starts a line -->
          <div v-if="item.details.length" class="overflow-hidden text-muted-foreground">
            <div class="-ml-4 flex flex-wrap items-center gap-y-1">
              <span v-for="cell in item.details" :key="cell.id" class="inline-flex items-center">
                <span aria-hidden="true" class="w-4 text-center">·</span>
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
        <div v-for="cell in item.trailing" :key="cell.id" class="-my-1.5 -mr-1 shrink-0">
          <FlexRender :render="compactRenderer(cell)" :props="cell.getContext()" />
        </div>
      </li>
      <li v-if="!compactRows.length" class="flex h-24 items-center justify-center text-sm">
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
              :class="(header.column.columnDef.meta as any)?.headerClass"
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
                :class="(cell.column.columnDef.meta as any)?.cellClass"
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
        Page {{ currentPageIndex + 1 }} of {{ totalPages }}
      </Caption>
      <div class="flex items-center gap-1">
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanPreviousPage()"
          @click="goToPage(0)"
        >
          <ChevronsLeftIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanPreviousPage()"
          @click="goToPage(currentPageIndex - 1)"
        >
          <ChevronLeftIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanNextPage()"
          @click="goToPage(currentPageIndex + 1)"
        >
          <ChevronRightIcon class="size-4" />
        </Button>
        <Button
          variant="outline"
          size="icon-sm"
          :disabled="!table.getCanNextPage()"
          @click="goToPage(totalPages - 1)"
        >
          <ChevronsRightIcon class="size-4" />
        </Button>
      </div>
    </div>
  </div>
</template>
