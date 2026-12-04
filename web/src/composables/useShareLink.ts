import { useI18n } from 'vue-i18n'
import { useClipboard } from '@/composables/useClipboard'

/** Opens the system share sheet for a link, or copies it where there is none. */
export function useShareLink() {
  const { t } = useI18n()
  const { copy } = useClipboard()

  async function share(url: string, title?: string) {
    if (navigator.share) {
      try {
        await navigator.share({ url, title, text: title })
        return
      } catch (err) {
        if (err instanceof DOMException && err.name === 'AbortError') return
      }
    }
    await copy(url, t('sharing.publicLink.copied'))
  }

  return { share }
}
