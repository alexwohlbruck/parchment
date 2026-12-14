export function getAddressDisplay(address: any) {
  if (!address) return ''

  // If we have a formatted address (from Google, etc), use it directly
  if (address.formatted && !address.street1) {
    return address.formatted
  }

  return streetLine(address)
}

/** "112 South Tryon Street #650": the street with the unit after it. */
function streetLine(address: any): string {
  return [address.street1, address.street2].filter(Boolean).join(' ')
}

export function getAddressSecondary(address: any) {
  if (!address) return ''

  // If we have a formatted address (from Google, etc), don't show secondary
  if (address.formatted && !address.street1) {
    return ''
  }

  // Otherwise build from structured components
  if (address.locality) {
    return `${address.locality}${
      address.region ? `, ${address.region}` : ''
    } ${address.postalCode || ''}`.trim()
  }

  return ''
}

export function getFullAddress(address: any) {
  if (!address) return ''

  // If we have formatted, use it
  if (address.formatted) {
    return address.formatted
  }

  // Otherwise build from components
  const parts = [
    streetLine(address),
    address.locality,
    address.region,
    address.postalCode,
  ].filter(Boolean)

  return parts.join(', ')
}
