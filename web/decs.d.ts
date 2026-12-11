declare module '@morev/vue-transitions'
declare module 'path'

declare global {
  interface Window {
    __playwright?: boolean
    __map?: unknown
    __parchmentMap?: unknown
    __osmDevCallback?: (redirectUrl: string) => Promise<void>
  }
}

export {}
