import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { shallowRef } from 'vue'
import { writeFileSync } from 'node:fs'
import SpeechSettings from './SpeechSettings.vue'
import { useNavigationPreferencesStore } from '@/stores/preferences/navigation-preferences.store'
import type { SpeechCatalog } from '@server/types/speech.types'
import english from '@/lib/i18n/en-US.json'

const mocks = vi.hoisted(() => ({ speak: vi.fn(), releaseSpeech: vi.fn(), unlockSpeech: vi.fn() }))
vi.mock('@/services/speech/speech.service', () => mocks)
vi.mock('@/components/ui/kbd/Kbd.vue', () => ({ default: { template: '<kbd />' } }))
const catalog = shallowRef<SpeechCatalog | null>(null)
vi.mock('@/composables/speech/useSpeechCatalog', () => ({ useSpeechCatalog: () => ({ catalog }) }))
vi.mock('@/lib/i18n', () => {
  const t = (key: string) => key === 'guidance.settings.speechSample' ? 'In 200 feet, turn right, then keep left.' : key
  return { storedLocale: { value: 'en-US' }, i18n: { global: { t } }, translate: t }
})
const translate = (key: string) => key.split('.').reduce((value: any, part) => value?.[part], english) ?? key
let wrapper: ReturnType<typeof mount> | undefined
beforeEach(() => { localStorage.clear(); setActivePinia(createPinia()); catalog.value = null; vi.clearAllMocks() })
afterEach(() => wrapper?.unmount())
const render = () => mount(SpeechSettings, { global: { mocks: { $t: translate }, stubs: { VoicePicker: true } } })

describe('speech settings', () => {
  it('explains browser fallback when no server voices are available', () => {
    wrapper = render()
    expect(wrapper.text()).toContain("browser's voice")
    expect(wrapper.findAll('[role="combobox"]')).toHaveLength(1)
  })
  it('shows the chosen voice by name and previews the selected rate', async () => {
    catalog.value = { model: 'kokoro:v1.0', voices: [{ id: 'af_heart', name: 'Heart', language: 'en-US' }, { id: 'ef_dora', name: 'Dora', language: 'es' }], rate: { min: .75, max: 1.5, default: 1, native: true }, inflection: false }
    useNavigationPreferencesStore().speech = { rate: 1.25, voices: { 'en-US': 'af_heart' } }
    wrapper = render()
    expect(wrapper.text()).toContain('Heart')
    await wrapper.findAll('button').find(b => b.text() === 'Listen')!.trigger('click')
    expect(mocks.unlockSpeech).toHaveBeenCalledOnce()
    expect(mocks.speak).toHaveBeenCalledWith('In 200 feet, turn right, then keep left.', expect.objectContaining({ lang: 'en-US', voice: 'af_heart', rate: 1.25, urgent: true }))
    if (process.env.SPEECH_PREVIEW_HTML) writeFileSync(process.env.SPEECH_PREVIEW_HTML, wrapper.html())
  })
  it('releases speech on unmount once the voice picker has been opened', async () => {
    catalog.value = { model: 'kokoro:v1.0', voices: [{ id: 'af_heart', name: 'Heart', language: 'en-US' }], rate: { min: .75, max: 1.5, default: 1, native: true }, inflection: false }
    wrapper = render()
    await wrapper.findAll('button').find(b => b.text().includes('Automatic'))!.trigger('click')
    wrapper.unmount()
    wrapper = undefined
    expect(mocks.releaseSpeech).toHaveBeenCalledOnce()
  })
})
