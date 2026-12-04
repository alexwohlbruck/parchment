/** Tracked items (vehicles today) as markers, shown while the Trackers layer is on. */

import { computed } from 'vue'
import {
  BaseMarkerLayer,
  type MarkerData,
} from './base-marker-layer'
import { useVehiclesStore } from '@/stores/vehicles.store'
import { useLayersStore } from '@/stores/layers/layers.store'
import { markerComponent } from '@/services/map/marker-components'
import { VEHICLE_TYPE_LABELS } from '@/lib/transit/vehicle-mode-mapping'
import type { VehicleType } from '@/types/trip.types'

export class TrackerLocationsLayer extends BaseMarkerLayer {
  private vehiclesStore = useVehiclesStore()

  constructor() {
    const layersStore = useLayersStore()
    const isEnabled = computed(() => {
      const layer = layersStore.layers.find(
        l => l.configuration?.id === 'trackers-locations'
      )
      return layer?.visible ?? false
    })

    super({
      idPrefix: 'tracker-',
      component: markerComponent('tracker'),
      enabled: isEnabled,
      zIndex: 2,
    })
  }

  protected getData(): MarkerData[] {
    return this.vehiclesStore.activeVehicles
      .filter((v) => v.lastKnownLocation)
      .map((v) => ({
        id: v.id,
        lngLat: {
          lat: v.lastKnownLocation!.lat,
          lng: v.lastKnownLocation!.lng,
        },
        props: {
          trackerId: v.id,
          trackerName: v.name || VEHICLE_TYPE_LABELS[v.type as VehicleType] || v.type,
          trackerType: v.type,
          updatedAt: v.locationUpdatedAt ? new Date(v.locationUpdatedAt) : undefined,
          staleness: this.vehiclesStore.getLocationStaleness(v),
        },
      }))
  }
}
