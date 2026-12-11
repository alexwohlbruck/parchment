import { computed, type ComputedRef } from 'vue'
import { BaseMarkerLayer, type MarkerData } from './base-marker-layer'
import { useLayersStore } from '@/stores/layers/layers.store'
import { useDevicesStore } from '@/stores/devices/devices.store'
import { markerComponent } from '@/services/map/marker-components'
import { deviceMarkers } from '@/lib/devices/devices'

/** The user's own devices: all of them with the Friends layer or the Devices tab, else only the one whose page is open. */
export class DeviceLocationsLayer extends BaseMarkerLayer {
  private devicesStore = useDevicesStore()
  private showAll: ComputedRef<boolean>

  constructor() {
    const layersStore = useLayersStore()
    const devicesStore = useDevicesStore()
    const showAll = computed(
      () =>
        devicesStore.listOpen ||
        (layersStore.layers.find((l) => l.configuration?.id === 'friends-locations')?.visible ?? false),
    )
    super({
      idPrefix: 'device-',
      component: markerComponent('device'),
      enabled: computed(() => showAll.value || !!devicesStore.openDeviceId),
      zIndex: 2,
    })
    this.showAll = showAll
  }

  protected getData(): MarkerData[] {
    return deviceMarkers(this.devicesStore.devices, {
      showAll: this.showAll.value,
      openDeviceId: this.devicesStore.openDeviceId,
    }).map(({ id, lng, lat, formFactor, name, updatedAt }) => ({
      id,
      lngLat: { lng, lat },
      props: { deviceId: id, formFactor, name, updatedAt },
    }))
  }
}
