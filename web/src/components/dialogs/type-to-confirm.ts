import { markRaw } from 'vue'
import { useAppService } from '@/services/app.service'
import TypeToConfirmForm from './TypeToConfirmForm.vue'

interface TypeToConfirmOptions {
  /** What the user has to type to enable the action. */
  confirmValue: string
  title: string
  description?: string
  warning?: string
  continueText?: string
}

export async function confirmTypeToDelete({
  confirmValue,
  warning = 'This action cannot be undone.',
  continueText = 'Delete',
  ...dialog
}: TypeToConfirmOptions): Promise<boolean> {
  const confirmed = await useAppService().componentDialog({
    component: markRaw(TypeToConfirmForm),
    props: { confirmValue, warning },
    destructive: true,
    contentClass: 'md:max-w-md lg:max-w-md',
    continueText,
    ...dialog,
  })
  return Boolean(confirmed)
}
