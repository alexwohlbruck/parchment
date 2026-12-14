import { describe, it, expect } from 'vitest'
import {
  getAddressDisplay,
  getAddressSecondary,
  getFullAddress,
} from './address-lines'

const structured = {
  street1: '1 Main St',
  locality: 'Springfield',
  region: 'IL',
  postalCode: '62701',
}
const formattedOnly = { formatted: '1 Main St, Springfield, IL' }

describe('address lines', () => {
  it('shows the street first and the city line second for a structured address', () => {
    expect(getAddressDisplay(structured)).toBe('1 Main St')
    expect(getAddressSecondary(structured)).toBe('Springfield, IL 62701')
    expect(getAddressSecondary({ street1: 'x', locality: 'Springfield' })).toBe(
      'Springfield',
    )
  })

  it('puts the suite after the street', () => {
    expect(getAddressDisplay({ ...structured, street2: '#650' })).toBe('1 Main St #650')
  })

  it('shows a formatted-only address on one line', () => {
    expect(getAddressDisplay(formattedOnly)).toBe(formattedOnly.formatted)
    expect(getAddressSecondary(formattedOnly)).toBe('')
  })

  it('builds the full address from parts unless one is given', () => {
    expect(getFullAddress(structured)).toBe('1 Main St, Springfield, IL, 62701')
    expect(getFullAddress({ ...structured, formatted: 'as given' })).toBe(
      'as given',
    )
  })

  it('is empty for no address', () => {
    expect(getAddressDisplay(null)).toBe('')
    expect(getAddressSecondary(undefined)).toBe('')
    expect(getFullAddress(null)).toBe('')
  })
})
