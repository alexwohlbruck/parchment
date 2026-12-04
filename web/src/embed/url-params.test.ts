import { describe, it, expect } from 'vitest'
import { urlParamReaders } from './url-params'

const { num, flag } = urlParamReaders(
  new URLSearchParams('zoom=12.5&bad=abc&on=1&off=0&no=false&bare'),
)

describe('urlParamReaders', () => {
  it('reads numbers, falling back when absent or not a number', () => {
    expect(num('zoom', 3)).toBe(12.5)
    expect(num('bad', 3)).toBe(3)
    expect(num('missing', 3)).toBe(3)
    expect(num('bare', 3)).toBe(0)
  })

  it('reads flags: anything but 0 or false is on', () => {
    expect(flag('on', false)).toBe(true)
    expect(flag('bare', false)).toBe(true)
    expect(flag('off', true)).toBe(false)
    expect(flag('no', true)).toBe(false)
    expect(flag('missing', true)).toBe(true)
  })
})
