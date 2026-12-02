/**
 * The embed's storage: in memory, gone with the frame.
 *
 * The embed runs on the app's own origin, so its `localStorage` *is* the
 * signed-in user's. Every store it boots persists through `useStorage` — the
 * map settings, the camera, layer visibility, the theme — so a marketing page
 * flying its camera around would rewrite the camera and theme of anybody who
 * had the app open in another tab. It would also read their session, which
 * an anonymous showcase has no business holding.
 *
 * So `window.localStorage` is replaced before any store exists. This module
 * must be the first import of `embed/main.ts`: ES modules evaluate in import
 * order, and the stores read storage the moment they are first used.
 */
class MemoryStorage implements Storage {
  private items = new Map<string, string>()

  get length() {
    return this.items.size
  }
  clear() {
    this.items.clear()
  }
  getItem(key: string) {
    return this.items.has(key) ? this.items.get(key)! : null
  }
  key(index: number) {
    return [...this.items.keys()][index] ?? null
  }
  removeItem(key: string) {
    this.items.delete(key)
  }
  setItem(key: string, value: string) {
    this.items.set(key, String(value))
  }
}

export const embedStorage = new MemoryStorage()

Object.defineProperty(window, 'localStorage', {
  value: embedStorage,
  configurable: true,
})
