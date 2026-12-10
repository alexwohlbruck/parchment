import { ref } from 'vue'
import { defineStore } from 'pinia'
import { useLocationService } from '@/services/friends/location-share.service'
import type { AccountScope } from '@/types/account-scope.types'

/** "Let me know when friends check my location", kept in step across the user's sessions. */
export const useLocationSettingsStore = defineStore('location-settings', () => {
  const locationService = useLocationService()
  const notifyOnLook = ref(false)
  const loaded = ref(false)

  async function load() {
    notifyOnLook.value = (await locationService.getSharingSettings()).notifyOnLook
    loaded.value = true
  }

  async function setNotifyOnLook(value: boolean) {
    const previous = notifyOnLook.value
    notifyOnLook.value = value
    try {
      notifyOnLook.value = (await locationService.setNotifyOnLook(value)).notifyOnLook
    } catch (error) {
      notifyOnLook.value = previous
      throw error
    }
  }

  function clear() {
    notifyOnLook.value = false
    loaded.value = false
  }

  return { notifyOnLook, loaded, load, setNotifyOnLook, clear }
})

export const locationSettingsAccountScope: AccountScope = {
  storeId: useLocationSettingsStore.$id,
  clear: () => useLocationSettingsStore().clear(),
}
