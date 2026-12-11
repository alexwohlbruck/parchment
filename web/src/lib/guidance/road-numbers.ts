// Road numbers as US navigation reads them aloud: "I-485" is "I 4 85", not "I four hundred eighty-five".

const STATES = new Set([
  'AL', 'AK', 'AZ', 'AR', 'CA', 'CO', 'CT', 'DE', 'FL', 'GA', 'HI', 'ID', 'IL', 'IN', 'IA', 'KS', 'KY', 'LA', 'ME', 'MD',
  'MA', 'MI', 'MN', 'MS', 'MO', 'MT', 'NE', 'NV', 'NH', 'NJ', 'NM', 'NY', 'NC', 'ND', 'OH', 'OK', 'OR', 'PA', 'RI', 'SC',
  'SD', 'TN', 'TX', 'UT', 'VT', 'VA', 'WA', 'WV', 'WI', 'WY', 'SR',
])

const ROAD = /\b(I|US|[A-Z]{2})[- ](\d{1,4})([NSEW]?)\b/g

/** "485" as "4 85", "405" as "4 oh 5", "1010" as "10 10"; one and two digits stay whole. */
export function spokenNumber(digits: string, zero: string): string {
  if (digits.length === 3) return `${digits[0]} ${digits[1] === '0' ? `${zero} ${digits[2]}` : digits.slice(1)}`
  if (digits.length === 4) return `${digits.slice(0, 2)} ${digits[2] === '0' ? `${zero} ${digits[3]}` : digits.slice(2)}`
  return digits
}

/** Rewrites the road numbers in `text` the way they're said, for a speech `lang` such as `en-US` or `es-ES`. */
export function spokenRoadNumbers(text: string, lang: string): string {
  const zero = lang.toLowerCase().startsWith('es') ? 'cero' : 'oh'
  return text.replace(ROAD, (match, prefix: string, digits: string, bound: string) => {
    if (prefix !== 'I' && prefix !== 'US' && !STATES.has(prefix)) return match
    const name = prefix === 'I' ? 'I' : prefix.split('').join(' ')
    return [name, spokenNumber(digits, zero), bound].filter(Boolean).join(' ')
  })
}
