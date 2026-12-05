import { describe, expect, test } from 'vitest'
import { friendDisplayName, fullName, nameInitials } from './display-name'

describe('fullName', () => {
  test('joins whichever parts are set', () => {
    expect(fullName({ firstName: 'Ada', lastName: 'Lovelace' })).toBe('Ada Lovelace')
    expect(fullName({ firstName: 'Ada', lastName: null })).toBe('Ada')
    expect(fullName({})).toBe('')
  })
})

describe('friendDisplayName', () => {
  test('prefers the friend name', () => {
    expect(friendDisplayName({ friendName: 'Ada', friendHandle: 'ada@x.org' })).toBe('Ada')
  })

  test('falls back to the handle alias', () => {
    expect(friendDisplayName({ friendName: null, friendHandle: 'ada@x.org' })).toBe('ada')
  })
})

describe('nameInitials', () => {
  test('takes the first letter of the first two words', () => {
    expect(nameInitials('ada king lovelace')).toBe('AK')
  })

  test('takes the first two letters of a single word', () => {
    expect(nameInitials('ada')).toBe('AD')
  })

  test('stands in a question mark for an empty name', () => {
    expect(nameInitials('  ')).toBe('?')
  })
})
