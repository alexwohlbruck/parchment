import { db, connection } from '../db'
import { users as usersSchema } from '../schema/users.schema'
import { usersToRoles } from '../schema/users-roles.schema'
import { syncPermissionsAndRoles } from './sync-permissions'
import { bootstrapAdmin } from './bootstrap-admin'

/**
 * Populate the DB with initial data that is required for the app to work properly,
 * such as permissions and roles.
 * Run this script whenever updating roles or permissions using `bun seed`
 */

await syncPermissionsAndRoles()
console.info('Permissions and roles synced')

// Insert initial user if none exist.
const users = await db.select().from(usersSchema).limit(1)
if (users.length === 0) {
  const admin = bootstrapAdmin(process.env, process.argv.slice(2))

  const [user] = await db
    .insert(usersSchema)
    .values({
      id: '1',
      ...admin,
      // The bootstrap user already has its profile provided here, so mark
      // onboarding complete — otherwise it's forced through the multi-step
      // onboarding dialog on first sign-in (and e2e signin never reaches the app).
      onboardingCompletedAt: new Date(),
    })
    .returning()

  console.info(`Inserted admin ${admin.email}`)

  await db.insert(usersToRoles).values({
    userId: user.id,
    roleId: 'admin',
  })

  console.info(`Assigned admin role to ${admin.email}`)
}

console.log('Seed finished')

await connection.end()
