<script setup lang="ts">
import { ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group'
import { Label } from '@/components/ui/label'
import { Textarea } from '@/components/ui/textarea'
import { REPORT_REASONS, type ReportReason } from '@/types/moderation.types'
import { REASON_LABEL_KEYS } from '@/lib/moderation/report-target'

const { t } = useI18n()

const reason = ref<ReportReason>('spam')
const details = ref('')

defineExpose({ submit: () => ({ reason: reason.value, details: details.value }) })
</script>

<template>
  <div class="flex flex-col gap-4">
    <RadioGroup v-model="reason" orientation="vertical" class="gap-3">
      <div v-for="option in REPORT_REASONS" :key="option" class="flex items-center gap-3">
        <RadioGroupItem :id="`report-${option}`" :value="option" />
        <Label :for="`report-${option}`">{{ t(`moderation.reasons.${REASON_LABEL_KEYS[option]}`) }}</Label>
      </div>
    </RadioGroup>
    <Textarea v-model="details" :placeholder="t('moderation.detailsLabel')" maxlength="500" rows="3" />
  </div>
</template>
