import { describe, test, expect } from 'vitest'
import { headingToBearing } from '@/lib/map-objects/kinds/furniture'
import { sportPropInstance } from './sports'

describe('sports props', () => {
  const at = (props: Record<string, unknown>) =>
    sportPropInstance({ properties: { id: 'way/1', ...props } }, -80.84, 35.19)

  test('a net spans the width barrelman measured', () => {
    const net = at({ kind: 'tennis-net', direction: '90', width: 12.8 })!
    expect(net.model).toBe('tennis-net')
    expect(net.width).toBe(12.8)
    expect(headingToBearing(net.heading)).toBeCloseTo(90, 6)
  })

  test('surfaces, markings and unfaced props draw no object', () => {
    expect(at({ kind: 'surface', sport: 'tennis' })).toBeNull()
    expect(at({ kind: 'lines', sport: 'tennis' })).toBeNull()
    expect(at({ kind: 'basketball-hoop' })).toBeNull()
  })
})
