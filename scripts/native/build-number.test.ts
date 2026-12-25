import { expect, test } from 'bun:test'
import { nextBuildNumber, nextPhoneVersionCode } from './build-number'

test('nextBuildNumber keeps the stamped number when the store is behind it', () => {
  expect(nextBuildNumber(10029000, ['0.28.11', '1', '10028110'])).toBe(10029000)
})

test('nextBuildNumber goes one above the highest numeric build the store holds', () => {
  expect(nextBuildNumber(10029000, ['10029000', '10029003', '0.28.11'])).toBe(10029004)
})

test('nextPhoneVersionCode counts a Wear OS code as its phone code', () => {
  expect(nextPhoneVersionCode(10029000, [10029002, 20029005])).toBe(10029006)
  expect(nextPhoneVersionCode(10029000, [28110, 28111])).toBe(10029000)
})
