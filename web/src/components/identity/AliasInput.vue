<script setup lang="ts">
import { CircleAlert, CircleCheck } from 'lucide-vue-next'
import { Spinner } from '@/components/ui/spinner'
import { useLabelledControlId } from '@/components/ui/label'
import type { AliasStatus } from '@/composables/identity/useAliasAvailability'

defineProps<{
  id?: string
  status?: AliasStatus
  /** Shown after the alias, completing the handle. */
  domain?: string | null
  invalid?: boolean
  disabled?: boolean
  placeholder?: string
}>()

const alias = defineModel<string>({ required: true })
const labelledId = useLabelledControlId()
</script>

<template>
  <div
    class="flex items-center rounded-md border text-sm ring-offset-background transition-shadow focus-within:ring-1 focus-within:ring-inset focus-within:ring-ring"
    :class="invalid ? 'border-destructive' : 'border-input'"
  >
    <span class="pl-3 text-muted-foreground select-none shrink-0">@</span>
    <input
      :id="id ?? labelledId"
      :value="alias"
      class="min-w-0 flex-1 bg-transparent px-1 py-2 outline-none placeholder:text-muted-foreground disabled:cursor-not-allowed disabled:opacity-50"
      :placeholder="placeholder"
      :disabled="disabled"
      :aria-invalid="invalid || undefined"
      @input="alias = ($event.target as HTMLInputElement).value"
    />
    <Spinner v-if="status === 'checking'" size="icon" class="mr-3 text-muted-foreground shrink-0" />
    <CircleCheck v-else-if="status === 'available'" class="size-4 mr-3 text-forest-500 shrink-0" />
    <CircleAlert v-else-if="status === 'taken'" class="size-4 mr-3 text-destructive shrink-0" />
    <span v-if="domain" class="pr-3 text-muted-foreground select-none shrink-0">@{{ domain }}</span>
  </div>
</template>
