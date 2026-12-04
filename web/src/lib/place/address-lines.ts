export function getAddressDisplay(address: any) {
  if (!address) return ''

  // If we have a formatted address (from Google, etc), use it directly
  if (address.formatted && !address.street1) {
    return address.formatted
  }

  // Otherwise use structured address
  return address.street1 || ''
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
    address.street1,
    address.locality,
    address.region,
    address.postalCode,
  ].filter(Boolean)

  return parts.join(', ')
}
