import { describe, expect, it } from 'vitest'
import { stampMetadata } from './display-metadata'

describe('stampMetadata', () => {
  it('copies only the fields the metadata carries', () => {
    const row = { name: 'Old', description: 'Kept', icon: 'star', iconColor: 'red' }
    stampMetadata(row, { name: 'New', iconPack: 'maki' })
    expect(row).toEqual({ name: 'New', description: 'Kept', icon: 'star', iconPack: 'maki', iconColor: 'red' })
  })
})
