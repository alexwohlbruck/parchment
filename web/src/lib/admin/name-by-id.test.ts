import { describe, expect, it } from 'vitest'
import { nameById } from './name-by-id'

describe('nameById', () => {
  const roles = [{ id: '1', name: 'Admin' }]

  it('finds a row by id, whatever type the id arrives as', () => {
    expect(nameById(roles, '1')).toBe('Admin')
    expect(nameById(roles, 1)).toBe('Admin')
  })

  it('falls back to the id', () => {
    expect(nameById(roles, 'ghost')).toBe('ghost')
  })
})
