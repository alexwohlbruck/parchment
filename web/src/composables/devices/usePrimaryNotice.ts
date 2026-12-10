import { computed } from 'vue'
import { storeToRefs } from 'pinia'
import { useI18n } from 'vue-i18n'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { useLocationClock } from '@/composables/friends/useLocationClock'
import { isPrimaryQuiet } from '@/lib/devices/devices'

/**
 * Where the user's location is shared from, in words: the primary's name,
 * that it has gone quiet, or that no device shares it. Null until loaded.
 */
export function usePrimaryNotice() {
  const { t } = useI18n()
  const store = useDevicesStore()
  const { primary, loaded } = storeToRefs(store)
  const now = useLocationClock()

  const primaryName = computed(() => {
    const p = primary.value
    if (!p) return null
    return p.info?.name || t(`friends.devices.kind.${p.formFactor}Title`)
  })

  const sharedFrom = computed(() => {
    if (!loaded.value) return null
    return primaryName.value
      ? t('friends.devices.usingOther', { name: primaryName.value })
      : t('friends.devices.noPrimary')
  })

  /** A warning only: no primary, or one silent for a day. */
  const warning = computed(() => {
    if (!loaded.value) return null
    if (!primary.value) return t('friends.devices.noPrimary')
    return isPrimaryQuiet(primary.value, now.value.getTime())
      ? t('friends.devices.primaryQuiet', { name: primaryName.value })
      : null
  })

  return { sharedFrom, warning }
}
