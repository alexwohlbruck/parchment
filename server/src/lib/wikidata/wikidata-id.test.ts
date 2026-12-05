import { describe, expect, test } from 'bun:test'
import { isWikidataId } from './wikidata-id'

describe('isWikidataId', () => {
  test('accepts item ids', () => {
    expect(isWikidataId('Q42')).toBe(true)
    expect(isWikidataId('Q1')).toBe(true)
  })

  test('rejects anything that could change the request URL', () => {
    for (const id of ['', 'Q', 'Q0', 'q42', 'P31', 'Q42|Q43', 'Q42&action=x', '../Q42', 'Q42 ']) {
      expect(isWikidataId(id)).toBe(false)
    }
  })
})
