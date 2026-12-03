import type { DisplayChip } from '../../types/place.types'
import type { TranslateFn, TranslationKey } from '../i18n/i18n.types'
import { searchIdForTag } from '../category/searchable-tags'

// ── Chip definition ──────────────────────────────────────────────────────────
import { CHIP_DEFS, ChipKey } from './display-chip-defs'

/**
 * Locale key for a chip. The return type is what enforces coverage: if a chip
 * key has no `chips.<key>` entry in en-US, this stops compiling.
 */
function chipLabelKey(key: ChipKey): TranslationKey {
  return `chips.${key}`
}

/**
 * Look up the translated display label for a tag key+value combination.
 * Returns null if no curated chip exists for it.
 */
export function getChipLabel(
  key: string,
  value: string,
  t: TranslateFn,
): string | null {
  const lookupKey = `${key}_${value}`
  if (!(lookupKey in CHIP_DEFS)) return null
  return t(chipLabelKey(lookupKey as ChipKey))
}

// ── Root keys eligible for chip display ───────────────────────────────────────

/** Set of tag root keys that can become chips. */
const CHIP_ROOT_KEYS = new Set([
  'wheelchair', 'tactile_paving',
  'fee',
  'toilets', 'shower', 'changing_table',
  'internet_access',
  'outdoor_seating', 'indoor_seating', 'indoor', 'covered', 'heated', 'lit', 'air_conditioning',
  'smoking',
  'takeaway', 'delivery', 'drive_through',
  'reservation', 'self_service', 'parking',
  'breakfast', 'bar', 'cocktails', 'microbrewery', 'live_music',
  'organic', 'second_hand', 'bulk_purchase',
  'drinking_water',
  'dog', 'pets_allowed', 'kids_area', 'highchair',
  'lgbtq',
  'automated',
])

/** Tags that are always chips even though they contain a colon (not subtags). */
const CHIP_COLON_KEYS = new Set([
  'payment:cash', 'payment:credit_cards', 'payment:debit_cards',
  'payment:contactless', 'payment:apple_pay', 'payment:google_pay',
  'diet:vegan', 'diet:vegetarian', 'diet:halal', 'diet:kosher',
  'diet:gluten_free', 'diet:lactose_free', 'diet:pescetarian', 'diet:dairy_free',
])

// ── Special internet_access handling ─────────────────────────────────────────

/**
 * For `internet_access`, always create a chip from the root tag.
 * If `:fee` subtag exists, merge it into the label (Free Wi-Fi / Paid Wi-Fi).
 * The `:fee` subtag is consumed; other subtags (`:ssid`, `:password`) remain
 * as list items so their details are still visible.
 */
function resolveInternetChip(
  tags: Record<string, string>,
  t: TranslateFn,
): { chip: DisplayChip; consumedKeys: string[] } | null {
  const rootValue = tags['internet_access']
  if (!rootValue) return null

  const feeValue = tags['internet_access:fee']

  // Always consume the root key + :fee (if present)
  const consumedKeys = ['internet_access']
  if (feeValue !== undefined) consumedKeys.push('internet_access:fee')

  // Adjust label based on fee info
  if (rootValue === 'wlan' || rootValue === 'yes') {
    if (feeValue === 'no') {
      return {
        chip: {
          key: 'internet_access',
          value: rootValue,
          label: t('chips.internet_access_free'),
          icon: 'wifi',
          sentiment: 'positive',
          category: 'internet',
        },
        consumedKeys,
      }
    }
    if (feeValue === 'yes') {
      return {
        chip: {
          key: 'internet_access',
          value: rootValue,
          label: t('chips.internet_access_paid'),
          icon: 'wifi',
          sentiment: 'neutral',
          category: 'internet',
        },
        consumedKeys,
      }
    }
    if (feeValue === 'customers') {
      return {
        chip: {
          key: 'internet_access',
          value: rootValue,
          label: t('chips.internet_access_customers'),
          icon: 'wifi',
          sentiment: 'neutral',
          category: 'internet',
        },
        consumedKeys,
      }
    }
  }

  // No fee subtag — use the default chip label
  const lookupKey = `internet_access_${rootValue}`
  const def = CHIP_DEFS[lookupKey as ChipKey]
  if (!def) return null

  return {
    chip: {
      key: 'internet_access',
      value: rootValue,
      label: t(chipLabelKey(lookupKey as ChipKey)),
      ...def,
    },
    consumedKeys,
  }
}

// ── Main resolver ─────────────────────────────────────────────────────────────

export interface ChipResolution {
  chips: DisplayChip[]
  remainingTags: Record<string, string>
}

/**
 * Resolve display chips from raw OSM tags.
 *
 * Returns the list of chips and the remaining tags (with chip keys removed)
 * so the remaining tags can be rendered as list items in the OSM tags widget.
 */
export function resolveDisplayChips(
  tags: Record<string, string>,
  t: TranslateFn,
): ChipResolution {
  const chips: DisplayChip[] = []
  const consumed = new Set<string>()

  // 1. Handle internet_access specially (may merge :fee subtag)
  const internetResult = resolveInternetChip(tags, t)
  if (internetResult) {
    chips.push(internetResult.chip)
    for (const k of internetResult.consumedKeys) consumed.add(k)
  }

  // 2. Handle root-key chips
  // When a chip-eligible tag has subtags, we still create the chip but only
  // consume the root key. Subtags remain as list items for additional detail
  // (e.g. "Restrooms" chip + "Wheelchair: Yes" detail below).
  for (const [key, value] of Object.entries(tags)) {
    if (consumed.has(key)) continue

    if (CHIP_ROOT_KEYS.has(key)) {
      const lookupKey = `${key}_${value}`
      const def = CHIP_DEFS[lookupKey as ChipKey]
      if (def) {
        chips.push({ key, value, label: t(chipLabelKey(lookupKey as ChipKey)), ...def })
        consumed.add(key)
      }
    }
  }

  // 3. Handle colon-key chips (payment:*, diet:*)
  for (const [key, value] of Object.entries(tags)) {
    if (consumed.has(key)) continue

    if (CHIP_COLON_KEYS.has(key)) {
      const lookupKey = `${key}_${value}`
      const def = CHIP_DEFS[lookupKey as ChipKey]
      if (def) {
        chips.push({ key, value, label: t(chipLabelKey(lookupKey as ChipKey)), ...def })
        consumed.add(key)
      }
    }
  }

  for (const chip of chips) {
    const searchId = searchIdForTag(chip.key, chip.value, tags)
    if (searchId) chip.searchId = searchId
  }

  // 4. Build remaining tags
  const remainingTags: Record<string, string> = {}
  for (const [key, value] of Object.entries(tags)) {
    if (!consumed.has(key)) {
      remainingTags[key] = value
    }
  }

  return { chips, remainingTags }
}
