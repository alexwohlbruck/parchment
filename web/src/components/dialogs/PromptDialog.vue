<script setup lang="ts">
import { useForm, useIsFormValid } from 'vee-validate'
import { toTypedSchema } from '@vee-validate/zod'
import * as z from 'zod'
import type { PromptDialogOptions } from '@/types/app.types'

import { Input } from '@/components/ui/input'
import DialogFrame from './DialogFrame.vue'
import {
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form'

interface Props extends PromptDialogOptions {
  loading?: boolean
}
const props = defineProps<Props>()

const emit = defineEmits<{
  (e: 'submit', payload: string | null): void
}>()

const formSchema = toTypedSchema(
  z.object({
    promptInput: z.string().min(1),
  }),
)

const form = useForm({
  validationSchema: formSchema,
  initialValues: {
    promptInput: props.defaultValue || '',
  },
})

const isFormValid = useIsFormValid()

const onSubmit = form.handleSubmit(({ promptInput }) => {
  emit('submit', promptInput)
})
</script>

<template>
  <DialogFrame
    :title="props.title"
    :description="props.description"
    :cancel-text="props.cancelText"
    :continue-text="props.continueText"
    :loading="props.loading"
    :continue-disabled="!isFormValid"
    form-id="prompt"
    @dismiss="emit('submit', null)"
  >
    <form id="prompt" @submit="onSubmit">
      <FormField v-slot="{ componentField }" name="promptInput">
        <FormItem>
          <FormLabel v-if="props.label">{{ props.label }}</FormLabel>
          <FormControl>
            <Input
              id="prompt-input"
              v-bind="{ ...componentField, ...props.inputProps }"
              :disabled="props.loading"
            />
          </FormControl>
          <FormMessage />
        </FormItem>
      </FormField>
    </form>
  </DialogFrame>
</template>
