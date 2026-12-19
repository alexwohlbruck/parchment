<script setup lang="ts">
import { ref, shallowRef, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import dayjs from 'dayjs'
import localizedFormat from 'dayjs/plugin/localizedFormat'
import { SettingsSection } from '@/components/settings'
import { Badge } from '@/components/ui/badge'
import { Button } from '@/components/ui/button'
import { Spinner } from '@/components/ui/spinner'
import { Tabs, TabsList, TabsTrigger } from '@/components/ui/tabs'
import { fetchReports, updateReportStatus } from '@/services/moderation/moderation.service'
import { REASON_LABEL_KEYS, REPORT_TYPE_LABEL_KEYS } from '@/lib/moderation/report-target'
import { toast } from '@/lib/toast'
import { REPORT_STATUSES, type ContentReport, type ReportStatus } from '@/types/moderation.types'
import type { Serialized } from '@server/types/wire.types'

dayjs.extend(localizedFormat)

const { t } = useI18n()

const status = ref<ReportStatus>('open')
const reports = shallowRef<Serialized<ContentReport>[]>([])
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    reports.value = (await fetchReports(status.value)).data
  } finally {
    loading.value = false
  }
}

async function setStatus(report: Serialized<ContentReport>, next: ReportStatus) {
  try {
    await updateReportStatus(report.id, next)
    reports.value = reports.value.filter((r) => r.id !== report.id)
  } catch {
    toast.error(t('settings.reports.updateFailed'))
  }
}

watch(status, load, { immediate: true })
</script>

<template>
  <SettingsSection id="reports" :title="t('settings.reports.title')">
    <template #actions>
      <Tabs v-model="status">
        <TabsList>
          <TabsTrigger v-for="option in REPORT_STATUSES" :key="option" :value="option">
            {{ t(`settings.reports.status.${option}`) }}
          </TabsTrigger>
        </TabsList>
      </Tabs>
    </template>

    <div v-if="loading" class="flex justify-center py-6"><Spinner class="size-5" /></div>
    <p v-else-if="!reports.length" class="py-6 text-center text-sm text-muted-foreground">
      {{ t('settings.reports.empty') }}
    </p>
    <ul v-else class="flex flex-col divide-y">
      <li v-for="report in reports" :key="report.id" class="flex flex-col gap-2 py-3">
        <div class="flex items-center gap-2 text-sm">
          <Badge variant="secondary">{{ t(`settings.reports.types.${REPORT_TYPE_LABEL_KEYS[report.contentType]}`) }}</Badge>
          <span class="font-medium">{{ t(`moderation.reasons.${REASON_LABEL_KEYS[report.reason]}`) }}</span>
          <span class="ml-auto text-xs text-muted-foreground">{{ dayjs(report.createdAt).format('lll') }}</span>
        </div>
        <blockquote v-if="report.context.text" class="border-l-2 pl-3 text-sm whitespace-pre-line">
          {{ report.context.text }}
        </blockquote>
        <p v-if="report.details" class="text-sm text-muted-foreground">{{ report.details }}</p>
        <div class="flex flex-wrap items-center gap-x-3 gap-y-1 text-xs text-muted-foreground">
          <span v-if="report.context.authorName || report.authorKey">
            {{ t('settings.reports.author', { author: report.context.authorName ?? report.authorKey }) }}
          </span>
          <span v-if="report.context.placeName">{{ report.context.placeName }}</span>
          <span>
            {{ report.reporterEmail
              ? t('settings.reports.reportedBy', { email: report.reporterEmail })
              : t('settings.reports.deletedReporter') }}
          </span>
        </div>
        <div class="flex gap-2">
          <template v-if="report.status === 'open'">
            <Button size="sm" @click="setStatus(report, 'resolved')">{{ t('settings.reports.resolve') }}</Button>
            <Button size="sm" variant="outline" @click="setStatus(report, 'dismissed')">
              {{ t('settings.reports.dismiss') }}
            </Button>
          </template>
          <Button v-else size="sm" variant="outline" @click="setStatus(report, 'open')">
            {{ t('settings.reports.reopen') }}
          </Button>
        </div>
      </li>
    </ul>
  </SettingsSection>
</template>
