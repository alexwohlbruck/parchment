import { readFileSync } from 'node:fs'
import { resolve } from 'node:path'
import { describe, expect, it } from 'vitest'

import { formatLinkPath, linkPath } from './link-format'

const TABLE: { links: { name: string; input: string; path: string }[] } = JSON.parse(
  readFileSync(resolve(process.cwd(), 'src/test/fixtures/links/links.json'), 'utf8'),
)

describe('link format', () => {
  it.each(TABLE.links)('$name', ({ input, path }) => {
    expect(linkPath(input)).toBe(path)
  })

  it('leaves the app’s own paths to the router', () => {
    expect(formatLinkPath('/search?q=tacos')).toBeNull()
    expect(formatLinkPath('/place/coords/35/-80')).toBeNull()
    expect(formatLinkPath('/place?query=Park')).toBeNull()
  })
})
