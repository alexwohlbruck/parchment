import { normalizeName, sameName, typedName } from './name-match'

/**
 * The site's fullest spelling of its name, over the spelling a search was typed with:
 * "Boogie Lab Bakery & Bistro" for "Boogie Lab", in its own case rather than its logo's capitals.
 */
export function siteName(names: string[], read: string, typed: string): string {
  const named = names.find((candidate) => sameName(candidate, read) || typedName(typed, candidate))
  if (!named) return signCase(read)
  const base = normalizeName(named)
  const fuller = names.filter((candidate) => {
    const name = normalizeName(candidate)
    // A longer name, not a description: "Bakery & Bistro" after "Boogie Lab", never "coffee cup".
    return name === base || (name.startsWith(`${base} `) && /^[\p{Lu}\d&+]/u.test(candidate.slice(named.length).trim()))
  })
  const longest = Math.max(...fuller.map((candidate) => normalizeName(candidate).length))
  const [best] = fuller
    .filter((candidate) => normalizeName(candidate).length === longest)
    .sort((a, b) => capitalWords(a) - capitalWords(b))
  return signCase(best)
}

function capitalWords(name: string): number {
  return name.split(/\s+/).filter((word) => /\p{L}{2}/u.test(word) && word === word.toUpperCase()).length
}

/** "SUPERIORITY BURGER" as "Superiority Burger"; a short acronym like "SEY" or "NYC" stays. */
export function signCase(name: string): string {
  const words = name.split(/\s+/).filter((word) => /\p{L}/u.test(word))
  const shouting = words.length && capitalWords(name) === words.length && words.some((word) => word.length > 3)
  return shouting ? titleCase(name) : name
}

/** The geocoder's "Mcdonald Avenue" with the site's "McDonald", where the site writes the word in mixed case. */
export function siteCasing(street: string, site: string): string {
  const own = new Map(
    site
      .split(/[\s,]+/)
      .filter((word) => word !== word.toUpperCase() && word !== word.toLowerCase())
      .map((word) => [word.toLowerCase(), word]),
  )
  return street.replace(/\p{L}+/gu, (word) => own.get(word.toLowerCase()) ?? word)
}

/** "BROOKLYN" as "Brooklyn"; anything already in mixed case stays as written. */
export function titleCase(text: string): string {
  return text === text.toUpperCase()
    ? text.toLowerCase().replace(/(^|[\s\-/])(\p{L})/gu, (_, before, letter) => before + letter.toUpperCase())
    : text
}
