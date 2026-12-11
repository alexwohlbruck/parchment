import { computed, type Ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { useAppService } from '@/services/app.service'
import { useLocationClock } from '@/composables/friends/useLocationClock'
import { deviceKindKey, isDeviceFresh, type DeviceView } from '@/lib/devices/devices'
import { isUpdating } from '@/lib/friends/location-request'
import { formatTimeAgo } from '@/lib/time-format'

/** Labels, state and actions shared by a device's row and its page. */
export function useDevice(device: Ref<DeviceView | undefined>) {
  const { t } = useI18n()
  const store = useDevicesStore()
  const appService = useAppService()
  const now = useLocationClock()

  const name = computed(() => {
    const d = device.value
    if (!d) return ''
    return d.info?.name || t(`friends.devices.kind.${d.formFactor}Title`)
  })
  const model = computed(() => device.value?.info?.model ?? null)
  const kind = computed(() => (device.value ? t(`friends.devices.kind.${deviceKindKey(device.value)}`) : ''))
  const fresh = computed(() => !!device.value && isDeviceFresh(device.value, now.value.getTime()))
  const lastReportAgo = computed(() => {
    const at = device.value?.locationUpdatedAt
    return at ? formatTimeAgo(at, t, { now: now.value }) : null
  })
  const updating = computed(
    () =>
      !!device.value &&
      isUpdating(store.locating[device.value.id] ?? null, device.value.locationUpdatedAt, now.value.getTime()),
  )
  const battery = computed(() => {
    const level = device.value?.location?.battery
    return level == null ? null : Math.round(level * 100)
  })

  async function locate() {
    if (device.value) await store.locate(device.value.id).catch(() => undefined)
  }

  async function remove(): Promise<boolean> {
    if (!device.value) return false
    const confirmed = await appService.confirm({
      title: t('friends.devices.removeTitle', { name: name.value }),
      description: t('friends.devices.removeConfirmation'),
      continueText: t('general.remove'),
      cancelText: t('general.cancel'),
      destructive: true,
    })
    if (!confirmed) return false
    await store.remove(device.value.id)
    return true
  }

  return { name, model, kind, fresh, lastReportAgo, updating, battery, locate, remove }
}
