<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { useI18n } from 'vue-i18n'
import {
  Dialog,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog'
import {
  AlertDialog,
  AlertDialogContent,
  AlertDialogDescription,
  AlertDialogFooter,
  AlertDialogHeader,
  AlertDialogTitle,
} from '@/components/ui/alert-dialog'
import { Button } from '@/components/ui/button'

defineOptions({ inheritAttrs: false })

const props = withDefaults(
  defineProps<{
    title?: string
    description?: string
    cancelText?: string
    continueText?: string
    loading?: boolean
    destructive?: boolean
    continueDisabled?: boolean
    /** Makes Continue submit this form instead of emitting `continue`. */
    formId?: string
    /** Blocks dismissal by clicking outside. */
    alert?: boolean
    contentClass?: string
    footerClass?: string
    actionClass?: string
  }>(),
  { footerClass: 'flex flex-col sm:flex-row gap-2' },
)

const emit = defineEmits<{
  continue: []
  dismiss: []
}>()

const { t } = useI18n()

const parts = computed(() =>
  props.alert
    ? {
        Root: AlertDialog,
        Content: AlertDialogContent,
        Header: AlertDialogHeader,
        Title: AlertDialogTitle,
        Description: AlertDialogDescription,
        Footer: AlertDialogFooter,
      }
    : {
        Root: Dialog,
        Content: DialogContent,
        Header: DialogHeader,
        Title: DialogTitle,
        Description: DialogDescription,
        Footer: DialogFooter,
      },
)

const isOpen = ref(true)

watch(isOpen, open => {
  if (!open) emit('dismiss')
})

function close() {
  isOpen.value = false
}

defineExpose({ close })
</script>

<template>
  <component :is="parts.Root" :open="isOpen" @update:open="isOpen = $event">
    <component :is="parts.Content" :class="contentClass" v-bind="$attrs">
      <component :is="parts.Header" v-if="title || description">
        <component :is="parts.Title" v-if="title">{{ title }}</component>
        <component :is="parts.Description" v-if="description">
          {{ description }}
        </component>
      </component>

      <slot />

      <component :is="parts.Footer" :class="footerClass">
        <slot name="footer-start" />
        <Button
          type="button"
          variant="outline"
          :class="actionClass"
          :disabled="loading"
          @click="close"
        >
          {{ cancelText || t('general.cancel') }}
        </Button>
        <Button
          :type="formId ? 'submit' : 'button'"
          :form="formId"
          :variant="destructive ? 'destructive' : 'default'"
          :class="actionClass"
          :loading="loading"
          :disabled="continueDisabled || loading"
          @click="!formId && emit('continue')"
        >
          {{ continueText || t('general.continue') }}
        </Button>
      </component>
    </component>
  </component>
</template>
