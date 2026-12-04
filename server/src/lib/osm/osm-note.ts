import type { OsmNote, OsmNoteComment } from '../../types/integration.types'

// OSM returns a note as a GeoJSON Feature: position in the geometry, the rest in properties.
export function adaptNoteFeature(feature: any): OsmNote {
  const props = feature.properties ?? feature
  const coords = feature.geometry?.coordinates
  return {
    id: props.id,
    lat: props.lat ?? coords?.[1],
    lng: props.lon ?? coords?.[0],
    status: props.status,
    comments: (props.comments || []).map(
      (c: any): OsmNoteComment => ({
        date: c.date,
        uid: c.uid,
        user: c.user,
        action: c.action,
        text: c.text,
      }),
    ),
    createdAt: props.date_created,
    closedAt: props.closed_at,
  }
}
