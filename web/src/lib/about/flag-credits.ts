/** Whom to credit for one of the map's flag pictures, as Barrelman lists them. */
export interface FlagCredit {
  key: string
  title: string
  author: string
  license: string
  licenseUrl: string
  /** The page of the original picture. */
  source: string
}

const isText = (value: unknown): value is string => typeof value === 'string' && value.trim() !== ''
const isLink = (value: unknown): value is string => isText(value) && value.startsWith('https://')

function isFlagCredit(value: unknown): value is FlagCredit {
  if (typeof value !== 'object' || value === null) return false
  const credit = value as Record<string, unknown>
  return [credit.key, credit.title, credit.author, credit.license].every(isText) && isLink(credit.licenseUrl) && isLink(credit.source)
}

/** The complete credits in an answer; none for anything else. */
export function readFlagCredits(answer: unknown): FlagCredit[] {
  const credits = (answer as { credits?: unknown } | null)?.credits
  return Array.isArray(credits) ? credits.filter(isFlagCredit) : []
}
