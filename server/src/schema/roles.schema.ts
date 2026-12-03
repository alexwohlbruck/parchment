import { pgTable, text, boolean } from 'drizzle-orm/pg-core'

export const roles = pgTable('roles', {
  id: text('id').primaryKey(),
  name: text('name').notNull(),
  description: text('description').notNull(),
  isDefault: boolean('is_default').notNull().default(true),
})

export type Role = typeof roles.$inferSelect
export type NewRole = typeof roles.$inferInsert
