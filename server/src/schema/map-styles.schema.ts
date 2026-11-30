import { index, jsonb, pgTable, text, timestamp } from 'drizzle-orm/pg-core'
import { users } from './users.schema'
import type { MapStylePalette } from '../types/map-style.types'

export const mapStyles = pgTable(
  'map_styles',
  {
    id: text('id').primaryKey(),
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    name: text('name').notNull(),
    palette: jsonb('palette').$type<MapStylePalette>().notNull(),
    createdAt: timestamp('created_at').notNull().defaultNow(),
    updatedAt: timestamp('updated_at').notNull().defaultNow(),
  },
  table => [index('map_styles_user_id_idx').on(table.userId)],
)

export type MapStyleRow = typeof mapStyles.$inferSelect
