import { afterAll, beforeAll, describe, expect, test } from 'bun:test'
import { eq, inArray } from 'drizzle-orm'
import { db } from '../../db'
import { users } from '../../schema/users.schema'
import { sessions } from '../../schema/sessions.schema'
import { deviceCodes } from '../../schema/device-codes.schema'
import { generateId } from '../../lib/id'
import { hashSecret } from '../../lib/auth/secret-hash'
import { publicSessionId } from '../../lib/auth/public-session-id'
import {
  approveDeviceCode,
  denyDeviceCode,
  describeDeviceCode,
  pollDeviceCode,
  requestDeviceCode,
  sweepDeviceCodes,
} from './device-code.service'
import { revokeSession } from './user-sessions.service'

const RUN = Math.random().toString(36).slice(2, 8)
const userId = generateId()
const watch = () => ({ platform: 'wearos' as const, model: 'Pixel Watch 3', deviceId: crypto.randomUUID() })
const seconds = (from: Date, s: number) => new Date(from.getTime() + s * 1000)

async function phoneSession(): Promise<string> {
  const id = `phone-${generateId()}`
  await db.insert(sessions).values({ id, userId, expiresAt: new Date(Date.now() + 86_400_000) })
  return id
}

beforeAll(async () => {
  await db.insert(users).values({
    id: userId,
    email: `device-code-${RUN}@parchment.test`,
    alias: `device_code_${RUN}`,
    signingKey: 'sig',
    encryptionKey: 'enc',
  })
})

afterAll(async () => {
  await db.delete(sessions).where(eq(sessions.userId, userId))
  await db.delete(users).where(eq(users.id, userId))
})

describe('device code sign-in', () => {
  test('happy path: request, wait, approve, collect once', async () => {
    const start = new Date()
    const issue = await requestDeviceCode(watch(), start)
    expect(issue).toMatchObject({ interval: 5, expiresIn: 600 })
    expect(issue.verificationUri).toEndWith('/link')

    const [stored] = await db.select().from(deviceCodes).where(eq(deviceCodes.userCode, issue.userCode))
    expect(stored.deviceCodeHash).toBe(hashSecret(issue.deviceCode))

    expect((await pollDeviceCode(issue.deviceCode, seconds(start, 5))).outcome).toBe('authorization_pending')

    const typed = `${issue.userCode.slice(0, 3).toLowerCase()} ${issue.userCode.slice(3)}`
    expect(await describeDeviceCode(typed)).toMatchObject({ platform: 'wearos', model: 'Pixel Watch 3' })

    const parent = await phoneSession()
    expect(await approveDeviceCode(userId, parent, typed)).toBe('done')

    const collected = await pollDeviceCode(issue.deviceCode, seconds(start, 10))
    expect(collected.outcome).toBe('approved')
    if (collected.outcome !== 'approved') return
    expect(collected.grant.sessionId).toBe(publicSessionId(collected.grant.token))
    const [child] = await db.select().from(sessions).where(eq(sessions.id, collected.grant.token))
    expect(child.parentSessionId).toBe(parent)
    expect(child.userAgent).toBe('Parchment (Wear OS; Pixel Watch 3)')

    expect((await pollDeviceCode(issue.deviceCode, seconds(start, 15))).outcome).toBe('expired')
    expect(await approveDeviceCode(userId, parent, issue.userCode)).toBe('not-found')
  })

  test('tells a watch polling faster than the interval to slow down', async () => {
    const start = new Date()
    const { deviceCode } = await requestDeviceCode(watch(), start)

    expect((await pollDeviceCode(deviceCode, seconds(start, 1))).outcome).toBe('authorization_pending')
    expect((await pollDeviceCode(deviceCode, seconds(start, 2))).outcome).toBe('slow_down')
    expect((await pollDeviceCode(deviceCode, seconds(start, 8))).outcome).toBe('authorization_pending')
  })

  test('expires after 10 minutes, and an expired code cannot be approved', async () => {
    const start = new Date(Date.now() - 601_000)
    const { deviceCode, userCode } = await requestDeviceCode(watch(), start)

    expect((await pollDeviceCode(deviceCode)).outcome).toBe('expired')
    expect(await describeDeviceCode(userCode)).toBeNull()
    expect(await approveDeviceCode(userId, await phoneSession(), userCode)).toBe('not-found')
  })

  test('a wrong code finds nothing and signs nobody in', async () => {
    const { userCode } = await requestDeviceCode(watch())
    const wrong = userCode === 'AAAAAA' ? 'BBBBBB' : 'AAAAAA'

    expect(await describeDeviceCode(wrong)).toBeNull()
    expect(await describeDeviceCode('0O1IL0')).toBeNull()
    expect(await approveDeviceCode(userId, await phoneSession(), wrong)).toBe('not-found')
    expect((await pollDeviceCode('pdc_not-a-real-code')).outcome).toBe('expired')
  })

  test('a denied code tells the watch so', async () => {
    const { deviceCode, userCode } = await requestDeviceCode(watch())

    expect(await denyDeviceCode(userCode)).toBe('done')
    expect((await pollDeviceCode(deviceCode)).outcome).toBe('denied')
    expect(await approveDeviceCode(userId, await phoneSession(), userCode)).toBe('not-found')
  })

  test('a watch session cannot approve another watch', async () => {
    const first = await requestDeviceCode(watch())
    const parent = await phoneSession()
    await approveDeviceCode(userId, parent, first.userCode)
    const collected = await pollDeviceCode(first.deviceCode, seconds(new Date(), 10))
    if (collected.outcome !== 'approved') throw new Error('expected approval')

    const second = await requestDeviceCode(watch())
    expect(await approveDeviceCode(userId, collected.grant.token, second.userCode)).toBe('not-allowed')
    expect(await describeDeviceCode(second.userCode)).not.toBeNull()
  })

  test("revoking the approver's session before the watch collects ends the sign-in", async () => {
    const { deviceCode, userCode } = await requestDeviceCode(watch())
    const parent = await phoneSession()
    await approveDeviceCode(userId, parent, userCode)

    await revokeSession(userId, publicSessionId(parent))

    expect((await pollDeviceCode(deviceCode, seconds(new Date(), 10))).outcome).toBe('expired')
  })

  test('the sweep drops expired codes and sessions nobody collected', async () => {
    const { userCode } = await requestDeviceCode(watch())
    await approveDeviceCode(userId, await phoneSession(), userCode)
    const [row] = await db.select().from(deviceCodes).where(eq(deviceCodes.userCode, userCode))

    await sweepDeviceCodes(seconds(new Date(), 601))

    expect(await db.select().from(deviceCodes).where(eq(deviceCodes.userCode, userCode))).toEqual([])
    expect(await db.select().from(sessions).where(inArray(sessions.id, [row.approvedSessionId!]))).toEqual([])
  })
})
