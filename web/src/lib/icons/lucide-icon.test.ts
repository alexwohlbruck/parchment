import { describe, expect, it } from 'vitest'
import { MapPinIcon } from 'lucide-vue-next'
import { resolveLucideIcon } from './lucide-icon'

describe('resolveLucideIcon', () => {
  it('resolves a bare name and a suffixed one to the same icon', () => {
    expect(resolveLucideIcon('MapPin')).toBe(MapPinIcon)
    expect(resolveLucideIcon('MapPinIcon')).toBe(MapPinIcon)
  })

  it('returns null for a missing or unknown name', () => {
    expect(resolveLucideIcon(undefined)).toBeNull()
    expect(resolveLucideIcon(null)).toBeNull()
    expect(resolveLucideIcon('')).toBeNull()
    expect(resolveLucideIcon('NotARealGlyph')).toBeNull()
  })

  it('does not hand back the package helpers that share the suffix', () => {
    expect(resolveLucideIcon('Icon')).toBeNull()
    expect(resolveLucideIcon('createLucide')).toBeNull()
  })
})
