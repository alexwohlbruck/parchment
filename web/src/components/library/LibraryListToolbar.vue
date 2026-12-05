<script setup lang="ts" generic="F extends string">
import { SearchInput } from '@/components/ui/search-input'
import { useI18n } from 'vue-i18n'
import { ArrowUpDownIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu'
import type { SortOrder } from '@/lib/library/library-sort'

defineProps<{
  placeholder: string
  sortOptions: { value: F; label: string }[]
  sortBy: F
  sortOrder: SortOrder
}>()

const emit = defineEmits<{ sort: [field: F] }>()

const search = defineModel<string>('search', { required: true })

const { t } = useI18n()
</script>

<template>
  <div class="relative flex items-center gap-2">
    <SearchInput class="flex-1" v-model="search"  :placeholder="placeholder" />

    <slot name="filters" />

    <DropdownMenu>
      <DropdownMenuTrigger as-child>
        <Button
          variant="outline"
          size="icon"
          class="h-10 w-10"
          :aria-label="t('general.sort')"
          :title="t('general.sort')"
        >
          <ArrowUpDownIcon class="h-4 w-4" />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align="end">
        <DropdownMenuItem
          v-for="option in sortOptions"
          :key="option.value"
          :class="{ 'font-medium': sortBy === option.value }"
          @click="emit('sort', option.value)"
        >
          {{ option.label }}
          {{ sortBy === option.value ? (sortOrder === 'asc' ? '↑' : '↓') : '' }}
        </DropdownMenuItem>
      </DropdownMenuContent>
    </DropdownMenu>

    <slot name="actions" />
  </div>
</template>
