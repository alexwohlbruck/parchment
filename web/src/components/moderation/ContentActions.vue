<script setup lang="ts">
import { computed, markRaw } from 'vue'
import { useI18n } from 'vue-i18n'
import { Ban, Ellipsis, Flag } from 'lucide-vue-next'
import ResponsiveDropdown from '@/components/responsive/ResponsiveDropdown.vue'
import type { MenuItemDefinition } from '@/components/responsive/menu.types'
import { Button } from '@/components/ui/button'
import ReportForm from './ReportForm.vue'
import { useAppService } from '@/services/app.service'
import { sendReport } from '@/services/moderation/moderation.service'
import { useBlocksStore } from '@/stores/moderation/blocks.store'
import { useAuthStore } from '@/stores/auth.store'
import { toast } from '@/lib/toast'
import type { ReportTarget } from '@/lib/moderation/report-target'
import type { ReportReason } from '@/types/moderation.types'

const props = defineProps<{
  target: ReportTarget
  /** Menu label for Report, e.g. "Report review". */
  reportLabel: string
}>()

const { t } = useI18n()
const appService = useAppService()
const blocksStore = useBlocksStore()
const authStore = useAuthStore()

const authorName = computed(() => props.target.authorName ?? props.target.authorKey ?? '')

async function report() {
  const result = (await appService.componentDialog({
    component: ReportForm,
    title: props.reportLabel,
    description: t('moderation.reportTitle'),
    continueText: t('moderation.send'),
    contentClass: 'md:max-w-md lg:max-w-md',
  })) as { reason: ReportReason; details: string } | false
  if (!result) return
  try {
    await sendReport(props.target, result.reason, result.details)
    toast.success(t('moderation.sent'))
  } catch {
    toast.error(t('moderation.sendFailed'))
  }
}

async function block() {
  const { authorKey } = props.target
  if (!authorKey) return
  const name = authorName.value
  const confirmed = await appService.confirm({
    title: t('moderation.blockTitle', { name }),
    description: t('moderation.blockDescription'),
    continueText: t('moderation.blockAction'),
    destructive: true,
  })
  if (!confirmed) return
  try {
    await blocksStore.block(authorKey, name)
    toast.success(t('moderation.blocked', { name }))
  } catch {
    toast.error(t('moderation.blockFailed', { name }))
  }
}

const items = computed<MenuItemDefinition[]>(() => [
  { type: 'item', label: props.reportLabel, icon: markRaw(Flag), onSelect: report },
  ...(props.target.authorKey
    ? [{
        type: 'item' as const,
        label: t('moderation.block', { name: authorName.value }),
        icon: markRaw(Ban),
        variant: 'destructive' as const,
        onSelect: block,
      }]
    : []),
])
</script>

<template>
  <ResponsiveDropdown v-if="authStore.me" :items="items">
    <template #trigger="{ open }">
      <Button
        size="icon"
        variant="ghost"
        class="size-7 text-muted-foreground"
        :aria-label="t('moderation.report')"
        @click.stop="open"
      >
        <Ellipsis class="size-4" />
      </Button>
    </template>
  </ResponsiveDropdown>
</template>
