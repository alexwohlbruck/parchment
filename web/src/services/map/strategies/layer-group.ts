import { MapStrategy } from '@/services/map/strategies/map-strategy'
import { Layer } from '@/types/map.types'
import { toRaw } from 'vue'

/** A collection of map layers created and torn down as one unit. */
export class MapLayerGroup {
  id: string
  protected layers: Map<string, Layer> = new Map()
  protected map: MapStrategy

  constructor(map: MapStrategy, id?: string) {
    this.map = map
    this.id = id || this._generateGroupId()
  }

  /**
   * Add a layer to this group
   */
  addLayer(layer: Layer, overwrite = false): void {
    const layerId = layer.configuration.id
    if (this.layers.has(layerId) && !overwrite) {
      console.warn(
        `Layer with id ${layerId} already exists in group ${this.id}.`,
      )
      return
    }

    try {
      // Convert reactive proxy to plain object to avoid proxy issues
      const plainLayer = toRaw(layer)
      this.map.addLayer(plainLayer, overwrite)
      this.layers.set(layerId, layer)
    } catch (error) {
      console.error(
        `Failed to add layer ${layerId} to group ${this.id}:`,
        error,
      )
    }
  }

  /**
   * Remove a layer from this group
   */
  removeLayer(layerId: string): void {
    if (this.layers.has(layerId)) {
      try {
        this.map.removeLayer(layerId)
        this.layers.delete(layerId)
      } catch (error) {
        console.error(
          `Failed to remove layer ${layerId} from group ${this.id}:`,
          error,
        )
      }
    }
  }

  /**
   * Clean up all layers and sources in this group
   */
  destroy(): void {

    // Remove all layers
    for (const layerId of this.layers.keys()) {
      this.removeLayer(layerId)
    }

    // Clean up sources that are only used by this group
    const sources = new Set(
      Array.from(this.layers.values())
        .map(l => l.configuration.source)
        .filter((source): source is string => typeof source === 'string'),
    )

    for (const sourceId of sources) {
      try {
        this.map.removeSource(sourceId)
      } catch (error) {
        // Source might be used by other layers, so this is not necessarily an error
        console.debug(`Could not remove source ${sourceId}:`, error)
      }
    }

    this.layers.clear()
  }

  private _generateGroupId(): string {
    return `map-group-${Math.random().toString(36).substring(2, 9)}`
  }
}

