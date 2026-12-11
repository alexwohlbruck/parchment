import { describe, expect, it } from 'vitest'
import { OPEN_SOURCE, openSourceCount } from './open-source'

describe('openSourceCount', () => {
  it('counts a project shared by several products once', () => {
    const shared = { name: 'Vue', url: 'https://vuejs.org' }
    expect(
      openSourceCount([
        { name: 'A', projects: [shared, { name: 'Go', url: 'https://go.dev' }] },
        { name: 'B', projects: [shared] },
      ]),
    ).toBe(2)
  })

  it('leaves the native apps\' groups off the web', () => {
    expect(OPEN_SOURCE.every(group => !group.platforms)).toBe(true)
  })
})
