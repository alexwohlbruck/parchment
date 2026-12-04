/** Choosing who can read a collection: the server, or only you. */
import { defineAsyncComponent, h, ref } from 'vue'
import type { ShowcaseEntry } from '@/embed/showcase-loader'

const PrivacyPicker = defineAsyncComponent(
  () => import('@/components/library/privacy/PrivacyPicker.vue'),
)

export default {
  render: () => {
    const scheme = ref<'server-key' | 'user-e2ee'>('user-e2ee')
    return () =>
      h(PrivacyPicker, {
        hasIdentity: true,
        modelValue: scheme.value,
        'onUpdate:modelValue': (v: 'server-key' | 'user-e2ee') => (scheme.value = v),
      })
  },
} satisfies ShowcaseEntry
