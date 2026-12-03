import { isTauri } from '@/lib/platform/tauri'

/**
 * Register the service worker (production web builds only — Tauri ships the
 * same dist inside a webview where a SW adds nothing but risk, and dev runs
 * without one). Updates install in the background, with an hourly check for
 * long-lived tabs. A new version takes over at once and reloads the page, but
 * only once `beforeReload` resolves, so it never cuts off work in progress.
 */
export async function setupPWA({ beforeReload }: { beforeReload?: () => Promise<void> } = {}): Promise<void> {
  if (!import.meta.env.PROD) return
  if (isTauri) return
  if (typeof navigator === 'undefined' || !('serviceWorker' in navigator)) {
    return
  }

  const { registerSW } = await import('virtual:pwa-register')
  let reloading = false
  registerSW({
    immediate: true,
    onNeedReload() {
      if (reloading) return
      reloading = true
      void (beforeReload?.() ?? Promise.resolve()).then(() => window.location.reload())
    },
    onRegisteredSW(_url, registration) {
      if (!registration) return
      setInterval(() => void registration.update(), 60 * 60 * 1000)
    },
  })
}
