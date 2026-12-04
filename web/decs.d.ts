declare module '@morev/vue-transitions'
declare module 'path'

declare global {
  interface Window {
    isTauri?: boolean
    __playwright?: boolean
    __map?: unknown
    __parchmentMap?: unknown
    __osmDevCallback?: (redirectUrl: string) => Promise<void>
    __TAURI_METADATA__?: {
      platform: string
    }
  }
}

export {}
