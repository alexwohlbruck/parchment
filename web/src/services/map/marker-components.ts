import type { Component } from 'vue'

export type MarkerComponentKey =
  | 'device'
  | 'friendLocation'
  | 'instructionPoint'
  | 'note'
  | 'routeBuilderTurnaround'
  | 'routeBuilderWaypoint'
  | 'searchResult'
  | 'timelineStop'
  | 'tracker'
  | 'transitVehicle'
  | 'userLocation'
  | 'waypoint'

export type MarkerComponents = Record<MarkerComponentKey, Component>

let registry: Partial<MarkerComponents> = {}

/** Map layers are services and cannot import components, so the app hands them over at start. */
export function setMarkerComponents(components: Partial<MarkerComponents>): void {
  registry = components
}

export function markerComponent(key: MarkerComponentKey): Component {
  const component = registry[key]
  if (!component) throw new Error(`Marker component "${key}" is not registered`)
  return component
}
