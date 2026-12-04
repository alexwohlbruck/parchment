import { sql, getTableColumns } from 'drizzle-orm'
import type { Table } from 'drizzle-orm'

export function createSelectFieldsWithGeometry(
  table: Table,
  geometryFieldName: string = 'geometry',
) {
  const columns = getTableColumns(table)
  const { [geometryFieldName]: geometryField, ...otherColumns } = columns

  return {
    ...otherColumns,
    lat: sql<number>`ST_Y(${geometryField})`,
    lng: sql<number>`ST_X(${geometryField})`,
  } as typeof otherColumns & {
    lat: ReturnType<typeof sql<number>>
    lng: ReturnType<typeof sql<number>>
  }
}

export function createPointFromCoordinates(lat: number, lng: number) {
  return sql`ST_GeomFromText(${'POINT(' + lng + ' ' + lat + ')'}, 4326)`
}
