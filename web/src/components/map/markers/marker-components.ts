import type { MarkerComponents } from '@/services/map/marker-components'
import FriendLocationMarker from './FriendLocationMarker.vue'
import InstructionPointMarker from './InstructionPointMarker.vue'
import NoteMarker from './NoteMarker.vue'
import RouteBuilderTurnaroundMarker from './RouteBuilderTurnaroundMarker.vue'
import RouteBuilderWaypointMarker from './RouteBuilderWaypointMarker.vue'
import SearchResultMarker from './SearchResultMarker.vue'
import TimelineStopMarker from './TimelineStopMarker.vue'
import TrackerMarker from './TrackerMarker.vue'
import TransitVehicleMarker from './TransitVehicleMarker.vue'
import UserLocationMarker from './UserLocationMarker.vue'
import WaypointMarker from './WaypointMarker.vue'

export const markerComponents: MarkerComponents = {
  friendLocation: FriendLocationMarker,
  instructionPoint: InstructionPointMarker,
  note: NoteMarker,
  routeBuilderTurnaround: RouteBuilderTurnaroundMarker,
  routeBuilderWaypoint: RouteBuilderWaypointMarker,
  searchResult: SearchResultMarker,
  timelineStop: TimelineStopMarker,
  tracker: TrackerMarker,
  transitVehicle: TransitVehicleMarker,
  userLocation: UserLocationMarker,
  waypoint: WaypointMarker,
}
