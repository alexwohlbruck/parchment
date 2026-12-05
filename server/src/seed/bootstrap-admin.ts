export interface BootstrapAdmin {
  email: string
  firstName: string | null
  lastName: string | null
  picture: string | null
}

type Env = Record<string, string | undefined>

/**
 * The first admin, from the environment (APP_TESTER_EMAIL wins so e2e runs sign
 * in as the tester) or `seed <first> <last> <email> <picture>`.
 */
export function bootstrapAdmin(env: Env, args: string[]): BootstrapAdmin {
  const pick = (value: string | undefined, arg: string | undefined) => value || arg || null
  const email = pick(env.APP_TESTER_EMAIL || env.SEED_EMAIL, args[2])
  if (!email) {
    throw new Error(
      'No users exist yet and no admin email was given. Set SEED_EMAIL to the address ' +
        'the first admin signs in with, or pass it as `seed <first> <last> <email>`.',
    )
  }
  return {
    email,
    firstName: pick(env.SEED_FIRST_NAME, args[0]),
    lastName: pick(env.SEED_LAST_NAME, args[1]),
    picture: pick(env.SEED_PICTURE, args[3]),
  }
}
