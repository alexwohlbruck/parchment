import type { CategoryResult } from '@/types/search.types'
import { nameLengthBonus } from '@server/lib/category/place-groups'

// ---------------------------------------------------------------------------
// Scoring helpers (mirrors server/src/services/search/category.service.ts logic)
//
// WHY duplicate? The client fetches all categories once (cached 24 h) and
// searches them locally for instant, zero-latency autocomplete. An API call
// per keystroke would add noticeable lag. The algorithm is small and stable;
// keep both in sync. Ideal long-term: extract to a shared/ package.
// ---------------------------------------------------------------------------

/**
 * Normalize a word for fuzzy comparison: lowercase, strip common suffixes.
 * Handles plural/gerund/past-tense so "restaurants" matches "Restaurant".
 */
function normalizeWord(w: string): string {
  return w
    .toLowerCase()
    .replace(/ies$/, 'y')   // parties → party
    .replace(/ves$/, 'f')   // knives → knife
    .replace(/ing$/, '')     // parking → park
    .replace(/ed$/, '')      // parked → park
    .replace(/s$/, '')       // racks → rack
}

/**
 * Word-level fuzzy score. Returns > 0 when all query words appear (via prefix)
 * in the target, 0 otherwise. Handles word order variations and plurals.
 */
function wordOverlapScore(query: string, target: string): number {
  const qWords = query.trim().split(/\s+/).map(normalizeWord).filter(Boolean)
  const tWords = target.toLowerCase().split(/\s+/).map(normalizeWord).filter(Boolean)
  if (qWords.length === 0 || tWords.length === 0) return 0

  const allMatch = qWords.every((qw) =>
    tWords.some((tw) => tw.startsWith(qw) || qw.startsWith(tw)),
  )
  if (!allMatch) return 0

  const lengthRatio = Math.min(qWords.length, tWords.length) / Math.max(qWords.length, tWords.length)
  return 60 * lengthRatio
}

/**
 * Score a single category against a search term using the same tiered
 * algorithm as the server. Returns 0 for no match.
 *
 * Scoring tiers:
 *   1000 exact name match
 *    800 exact alias match
 *    500 name starts with query
 *    400 alias starts with query
 *    250 name has query at word boundary
 *    200 alias has query at word boundary
 *    150 exact tag-value match
 *    100 name contains query anywhere
 *     80 alias contains query anywhere
 *     60 word-overlap fuzzy (plurals / partial prefixes)
 *     50 tag value contains query
 * Plus up to +50 length bonus (shorter names rank higher).
 */
export function scoreCategory(category: CategoryResult, query: string): number {
  const searchTerm = query.toLowerCase().trim()
  const normalizedTerm = normalizeWord(searchTerm)
  const terms = normalizedTerm !== searchTerm ? [searchTerm, normalizedTerm] : [searchTerm]

  let score = 0
  const nameLower = category.name.toLowerCase()

  // Name checks
  for (const term of terms) {
    if (nameLower === term) {
      score = Math.max(score, term === searchTerm ? 1000 : 950)
    } else if (nameLower.startsWith(term)) {
      score = Math.max(score, term === searchTerm ? 500 : 475)
    } else if (nameLower.includes(` ${term}`) || nameLower.includes(`${term} `)) {
      score = Math.max(score, term === searchTerm ? 250 : 225)
    } else if (nameLower.includes(term)) {
      score = Math.max(score, term === searchTerm ? 100 : 90)
    }
  }

  // Alias checks
  for (const alias of category.aliases || []) {
    const aliasLower = alias.toLowerCase()
    for (const term of terms) {
      if (aliasLower === term) {
        score = Math.max(score, term === searchTerm ? 800 : 760)
      } else if (aliasLower.startsWith(term)) {
        score = Math.max(score, term === searchTerm ? 400 : 380)
      } else if (aliasLower.includes(` ${term}`) || aliasLower.includes(`${term} `)) {
        score = Math.max(score, term === searchTerm ? 200 : 180)
      } else if (aliasLower.includes(term)) {
        score = Math.max(score, term === searchTerm ? 80 : 72)
      }
    }
  }

  // Tag value checks
  for (const tagValue of Object.values(category.tags ?? {})) {
    const tagLower = (tagValue as string).toLowerCase().replace(/_/g, ' ')
    if (tagLower === searchTerm) {
      score = Math.max(score, 150)
    } else if (tagLower.includes(searchTerm)) {
      score = Math.max(score, 50)
    }
  }

  // Word-overlap fuzzy fallback (fires for any query length, handles plurals)
  if (score === 0) {
    const nameOverlap = wordOverlapScore(searchTerm, nameLower)
    score += nameOverlap

    if (score === 0) {
      for (const alias of category.aliases || []) {
        const aliasOverlap = wordOverlapScore(searchTerm, alias.toLowerCase())
        if (aliasOverlap > 0) {
          score += aliasOverlap
          break
        }
      }
    }
  }

  if (score > 0) {
    score += nameLengthBonus(category)
  }

  return score
}
