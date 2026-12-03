import { describe, it, expect } from 'vitest'
import { translateYOf } from './close-transform'

describe('translateYOf', () => {
  it('reads Y from a 2D matrix', () => {
    expect(translateYOf('matrix(1, 0, 0, 1, 0, 312.5)')).toBe(312.5)
  })

  it('reads Y from a 3D matrix', () => {
    expect(
      translateYOf(
        'matrix3d(1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, 0, 480, 0, 1)',
      ),
    ).toBe(480)
  })

  it('is null when there is no matrix or no number', () => {
    expect(translateYOf('none')).toBeNull()
    expect(translateYOf('matrix(1, 0, 0, 1)')).toBeNull()
  })
})
