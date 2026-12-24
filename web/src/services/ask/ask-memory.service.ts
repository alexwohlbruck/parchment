import { useAskStore } from '@/stores/ask.store'
import { useAuthStore } from '@/stores/auth.store'
import { useAskPreferencesStore } from '@/stores/preferences/ask-preferences.store'
import { createRecentsStore } from '@/services/recents/recents-blob.service'
import type { AskMemory } from '@/types/ask.types'

/** What the user told Ask, end-to-end encrypted on the account like its conversations. */
const askMemories = createRecentsStore<AskMemory>({
  blobType: 'ask-memory',
  maxEntries: 50,
  identityOf: memory => memory.text.trim().toLowerCase(),
})

/** Facts Ask keeps between conversations, while the user saves conversations at all. */
export function useAskMemoryService() {
  const askStore = useAskStore()
  const authStore = useAuthStore()
  const askPreferences = useAskPreferencesStore()

  const userId = () => authStore.me?.id ?? null
  const publish = () => (askStore.memories = askMemories.list())

  async function load(): Promise<AskMemory[]> {
    const id = userId()
    if (!id) return []
    await askMemories.hydrate(id).catch(() => null)
    return publish()
  }

  /** The facts to send with a question; undefined turns memory off for it. */
  async function forQuestion(): Promise<string[] | undefined> {
    if (!userId() || !askPreferences.preferences.saveHistory) return undefined
    return (await load()).map(memory => memory.text)
  }

  function remember(text: string) {
    const id = userId()
    if (!id || !askPreferences.preferences.saveHistory) return
    askMemories.record({ text, at: Date.now() }, id)
    publish()
  }

  function forget(text: string) {
    const id = userId()
    if (!id) return
    askMemories.retain(memory => memory.text !== text, id)
    publish()
  }

  async function clear() {
    const id = userId()
    if (!id) return
    await askMemories.clear(id)
    askStore.memories = []
  }

  return { load, forQuestion, remember, forget, clear }
}
