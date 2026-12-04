import { pgTable, primaryKey, text } from 'drizzle-orm/pg-core'
import { users } from './users.schema'
import { roles } from './roles.schema'

export const usersToRoles = pgTable(
  'users_roles',
  {
    userId: text('user_id')
      .notNull()
      .references(() => users.id, { onDelete: 'cascade' }),
    roleId: text('role_id')
      .notNull()
      .references(() => roles.id, { onDelete: 'no action' }),
  },
  (t) => ({
    pk: primaryKey({ columns: [t.userId, t.roleId] }),
  }),
)

export type UserRole = typeof usersToRoles.$inferSelect
export type NewUserRole = typeof usersToRoles.$inferInsert
