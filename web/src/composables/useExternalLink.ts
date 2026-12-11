import { safeHref } from '@/lib/safe-href'

export function useExternalLink() {
  const openExternalLink = (rawUrl: string, target?: string) => {
    const url = safeHref(rawUrl)
    if (!url) {
      console.warn('useExternalLink: refusing to open', rawUrl)
      return
    }
    window.open(url, target || '_blank', 'noopener,noreferrer')
  }

  return {
    openExternalLink,
  }
}
