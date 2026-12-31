import { describe, expect, it } from 'vitest'
import { readFlagCredits } from './flag-credits'

const credit = {
  key: 'Q1414813',
  title: 'Flag of New York City',
  author: 'Zscout370',
  license: 'CC BY-SA 3.0',
  licenseUrl: 'https://creativecommons.org/licenses/by-sa/3.0/',
  source: 'https://commons.wikimedia.org/wiki/File:Flag_of_New_York_City.svg',
}

describe('readFlagCredits', () => {
  it('reads the list and leaves out what cannot be credited or linked', () => {
    const unsafe = { ...credit, source: 'javascript:alert(1)' }
    expect(readFlagCredits({ credits: [credit, { ...credit, author: ' ' }, unsafe, null] })).toEqual([credit])
  })

  it('is empty for an answer of another kind', () => {
    for (const answer of [null, undefined, '', 'Not found', [], {}, { credits: 'none' }]) expect(readFlagCredits(answer)).toEqual([])
  })
})
