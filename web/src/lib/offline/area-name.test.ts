import { describe, expect, it } from 'vitest'
import { pickAreaName, uniqueAreaName } from './area-name'

describe('pickAreaName', () => {
  it('takes the smallest town-like area around the centre', () => {
    const containers = [
      { name: 'Tompkins Square Park', placeType: 'Park' },
      { name: 'Manhattan', placeType: 'Borough' },
      { name: 'New York', placeType: 'City' },
    ]
    expect(pickAreaName(containers, { locality: 'New York', region: 'NY' })).toBe('Manhattan')
  })

  it('falls back to the address neighbourhood before its town', () => {
    expect(pickAreaName([{ name: 'Mecklenburg County', placeType: 'County' }], { neighborhood: 'NoDa', locality: 'Charlotte' })).toBe('NoDa')
    expect(pickAreaName([], { neighborhood: '', locality: 'Charlotte', region: 'NC' })).toBe('Charlotte')
    expect(pickAreaName([])).toBeNull()
  })
})

describe('uniqueAreaName', () => {
  it('keeps a free name', () => {
    expect(uniqueAreaName('NoDa', ['Charlotte'], 'Dec 12')).toBe('NoDa')
  })

  it('dates a name already taken', () => {
    expect(uniqueAreaName('Charlotte', ['Charlotte'], 'Dec 12')).toBe('Charlotte · Dec 12')
    expect(uniqueAreaName('Charlotte', ['Charlotte', 'Charlotte · Dec 12'], 'Dec 12')).toBe('Charlotte · Dec 12 · 2')
  })
})
