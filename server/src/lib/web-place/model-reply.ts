import { splitStreet } from './business-tags'
import { isBusinessPreset, isOsmHours, onPage } from './preset-schema'
import type { SiteBusiness } from './schema-org'

export function parseJson(reply: string): Record<string, unknown> | null {
  try {
    const data = JSON.parse(reply.slice(reply.indexOf('{'), reply.lastIndexOf('}') + 1))
    return data && typeof data === 'object' && !Array.isArray(data) ? data : null
  } catch {
    return null
  }
}

/** The business the model read, keeping only what the page text bears out. */
export function parseModelBusiness(reply: string, text: string): SiteBusiness | null {
  const data = parseJson(reply)
  if (!data) return null
  const value = (key: string) =>
    typeof data[key] === 'string' && (data[key] as string).trim() ? (data[key] as string).trim() : undefined
  const stated = (key: string) => {
    const found = value(key)
    return found && onPage(found, text) ? found : undefined
  }
  const name = stated('name')
  if (!name) return null
  const read = value('street')
  const street = read && streetOnPage(read, text) ? read : undefined
  const preset = value('preset')
  const hours = value('opening_hours')
  const hoursQuote = value('hours_quote')
  const phone = value('phone')
  const country = value('country')
  return {
    name,
    types: [],
    preset: preset && isBusinessPreset(preset) ? preset : undefined,
    address: {
      street,
      locality: stated('city'),
      region: stated('region'),
      postalCode: stated('postcode'),
      country: country && /^[A-Z]{2}$/i.test(country) ? country.toUpperCase() : undefined,
    },
    phone: phone && digitsOnPage(phone, text) ? phone : undefined,
    email: stated('email'),
    openingHours: hours && hoursQuote && onPage(hoursQuote, text) && isOsmHours(hours) ? hours : undefined,
    closed: data.closed === true,
    ...(data.opens_soon === true && { opensSoon: true }),
    ...(stated('branch') && { branch: stated('branch') }),
  }
}

/** The house number and street name both appear, however the page abbreviates "Street". */
function streetOnPage(street: string, text: string): boolean {
  if (onPage(street, text)) return true
  const { 'addr:housenumber': number, 'addr:street': name } = splitStreet(street.split(',')[0].trim())
  const word = name?.split(' ')[0]
  return !!number && !!word && onPage(`${number} ${word}`, text)
}

function digitsOnPage(phone: string, text: string): boolean {
  const digits = phone.replace(/\D/g, '').replace(/^1(?=\d{10}$)/, '')
  return digits.length >= 7 && text.replace(/\D/g, '').includes(digits)
}
