import { isFuzzyNearMatch } from '../../lib/category/category-match'
import { CUSTOM_ALIASES, DERIVED_CATEGORIES } from '../../lib/category/category-aliases'
import { CategoryResult } from '../../types/search.types'
import type { Language } from '../../lib/i18n/i18n.types'
import { getLanguageCode } from '../../lib/i18n/languages'
import { getPlaceCategory } from '../../lib/category/category-palette'
import { resolvePresetIcon } from '../../lib/place/place-icon'
import { PRESET_NAME_OVERRIDES } from '../../lib/osm/osm-presets'
import { PLACE_ATTRIBUTES } from '../../lib/category/place-attributes'
import { PLACE_GROUPS, nameLengthBonus, withoutReplacedPresets } from '../../lib/category/place-groups'
import { translate } from '../../lib/i18n/translate'
import { logError, logWarn } from '../../lib/logger'
import { placeTypeLabels } from '../../lib/category/icon-type-labels'

interface CachedCategoryData {
  categories: CategoryResult[]
  lastUpdated: string
}

// Cache by API language code (en, es) to avoid recomputing
const categoryCache = new Map<string, CachedCategoryData>()
const labelCache = new WeakMap<CategoryResult[], Record<string, string>>()
const failedBuilds = new Map<string, number>()
const BUILD_RETRY_MS = 5 * 60 * 1000

export class CategoryService {
  /**
   * Load all searchable categories/presets from OSM tagging schema
   * Returns categories with translations for the given language
   */
  loadCategories(language: Language = 'en-US'): CategoryResult[] {
    const apiLang = getLanguageCode(language)
    // Check cache first
    const cached = categoryCache.get(apiLang)
    if (cached) {
      return cached.categories
    }
    const failedAt = failedBuilds.get(apiLang)
    if (failedAt != null && Date.now() - failedAt < BUILD_RETRY_MS) {
      return categoryCache.get('en')?.categories ?? []
    }

    try {
      // Load presets directly since loadPresets is not exported
      const rawPresets = require('@openstreetmap/id-tagging-schema/dist/presets.min.json')

      // Load translations (OSM schema uses two-letter codes)
      let translations: any = {}
      let presetTranslations: any = {}
      try {
        const rawTranslations = require(`@openstreetmap/id-tagging-schema/dist/translations/${apiLang}.json`)
        translations = rawTranslations[apiLang] || {}
        presetTranslations = translations?.presets?.presets || {}
      } catch (error) {
        if (apiLang !== 'en') {
          try {
            const enTranslations = require('@openstreetmap/id-tagging-schema/dist/translations/en.json')
            translations = enTranslations.en || {}
            presetTranslations = translations?.presets?.presets || {}
          } catch (enError) {
            logWarn('Could not load translations for', undefined, { apiLang })
          }
        }
      }

      const categories: CategoryResult[] = []

      for (const [presetId, rawPreset] of Object.entries(rawPresets)) {
        const preset = rawPreset as any

        // Only include searchable presets that have meaningful tags
        const tags = preset.tags || {}
        const searchable = preset.searchable !== false

        if (!searchable || Object.keys(tags).length === 0) {
          continue
        }

        // Skip very generic presets that would match too many things
        const isGeneric = [
          'point',
          'line',
          'area',
          'vertex',
          'relation',
        ].includes(presetId)
        if (isGeneric) {
          continue
        }

        // Get localized name
        let localizedName =
          presetTranslations[presetId]?.name || preset.name || presetId

        // Build aliases from various sources
        const aliases: string[] = []

        // Rename the presets whose schema wording doesn't suit a map UI,
        // keeping the original as an alias so it stays searchable.
        const nameOverride =
          apiLang === 'en' ? PRESET_NAME_OVERRIDES[presetId] : undefined
        if (nameOverride && nameOverride !== localizedName) {
          aliases.push(localizedName)
          localizedName = nameOverride
        }

        // Add terms from translations if available
        const translationData = presetTranslations[presetId]
        if (translationData?.terms) {
          // terms is a comma-separated string, not an array
          const termsArray = typeof translationData.terms === 'string'
            ? translationData.terms.split(',').map((t: string) => t.trim()).filter(Boolean)
            : translationData.terms
          aliases.push(...termsArray)
        }

        // Add the English name if different from localized name
        if (language !== 'en' && preset.name !== localizedName) {
          aliases.push(preset.name)
        }

        // Add tag values as potential search terms
        Object.values(tags).forEach((tagValue: unknown) => {
          if (
            typeof tagValue === 'string' &&
            tagValue !== '*' &&
            !aliases.includes(tagValue)
          ) {
            aliases.push(tagValue.replace(/_/g, ' '))
          }
        })

        // Merge custom aliases (colloquial / regional / abbreviation overrides)
        const customAliases = CUSTOM_ALIASES[presetId]
        if (customAliases) {
          for (const a of customAliases) {
            if (!aliases.includes(a)) aliases.push(a)
          }
        }

        const rawIcon = preset.icon || 'maki-circle'
        // By preset rather than by icon name: half the iD schema names an icon
        // from a pack we do not ship, and the preset's own family answers for
        // it far better than a pin does.
        const resolved = resolvePresetIcon(presetId, rawIcon)

        const category: CategoryResult = {
          id: presetId,
          type: 'category',
          name: localizedName,
          description: this.getPresetDescription(
            preset,
            presetTranslations[presetId],
          ),
          icon: rawIcon,
          iconName: resolved.icon,
          iconPack: resolved.iconPack,
          iconCategory: getPlaceCategory(presetId),
          tags: tags,
          addTags: preset.addTags,
          geometry: preset.geometry || ['point'],
          fields: preset.fields,
          searchable: searchable,
          aliases: aliases.filter(Boolean), // Remove empty strings
        }

        categories.push(category)
      }

      // Sort categories by relevance (more specific tags first, then alphabetically)
      categories.sort((a, b) => {
        const aTagCount = Object.keys(a.tags).length
        const bTagCount = Object.keys(b.tags).length

        if (aTagCount !== bTagCount) {
          return bTagCount - aTagCount // More tags = more specific
        }

        return a.name.localeCompare(b.name)
      })

      // Derived categories go first, after the sort. The client loads only the
      // first 1000 (category.store), and a one-tag category sorts far past that,
      // so a derived one at the end was missing from the client's registry: the
      // results header fell back to the raw id and showed no icon.
      const derivedCategories: CategoryResult[] = []
      for (const derived of DERIVED_CATEGORIES) {
        const resolved = resolvePresetIcon(derived.id, derived.icon)
        derivedCategories.push({
          id: derived.id,
          type: 'category',
          name: derived.name,
          icon: derived.icon,
          iconName: resolved.icon,
          iconPack: resolved.iconPack,
          iconCategory: getPlaceCategory(derived.id),
          tags: derived.tags,
          geometry: ['point', 'area'],
          searchable: true,
          aliases: derived.aliases,
        })
      }
      const t = translate(language)
      for (const attribute of PLACE_ATTRIBUTES) {
        derivedCategories.push({
          id: attribute.id,
          type: 'category',
          name: t(`placeAttributes.${attribute.nameKey}`),
          icon: attribute.icon,
          iconName: attribute.icon,
          iconPack: 'lucide',
          iconCategory: attribute.category,
          tags: attribute.tagSets[0],
          tagSets: attribute.tagSets,
          geometry: ['point', 'area'],
          searchable: true,
          aliases: attribute.aliases,
        })
      }
      for (const group of PLACE_GROUPS) {
        const replaced = categories.find((c) => c.id === group.replaces)
        derivedCategories.push({
          id: group.id,
          type: 'category',
          name: t(`placeGroups.${group.nameKey}`),
          icon: group.icon,
          iconName: group.icon,
          iconPack: 'lucide',
          iconCategory: group.category,
          tags: {},
          geometry: ['point', 'area'],
          searchable: true,
          aliases: [
            ...group.aliases,
            ...(replaced ? [replaced.name, ...(replaced.aliases ?? [])] : []),
          ],
        })
      }
      categories.unshift(...derivedCategories)

      // Cache the results
      const cacheData: CachedCategoryData = {
        categories,
        lastUpdated: new Date().toISOString(),
      }
      categoryCache.set(apiLang, cacheData)
      failedBuilds.delete(apiLang)

      return categories
    } catch (error) {
      logError('Category build failed', error, { apiLang })
      failedBuilds.set(apiLang, Date.now())
      return categoryCache.get('en')?.categories ?? []
    }
  }

  /**
   * Search categories by name and aliases.
   * Simple substring matching — no fuzzy/stemming to avoid false positives.
   */
  searchCategories(
    query: string,
    language: Language = 'en',
    maxResults: number = 10,
  ): CategoryResult[] {
    if (!query || query.trim().length === 0) {
      return []
    }

    const categories = this.loadCategories(language)
    const searchTerm = query.toLowerCase().trim()

    return this._scoreCategories(categories, searchTerm, maxResults)
      .map((match) => match.category)
  }

  /**
   * Search categories and return results with their relevance scores.
   * Used by the search service to interleave categories with other result types.
   */
  searchCategoriesWithScores(
    query: string,
    language: Language = 'en',
    maxResults: number = 10,
  ): Array<{ category: CategoryResult; score: number }> {
    if (!query || query.trim().length === 0) {
      return []
    }

    const categories = this.loadCategories(language)
    const searchTerm = query.toLowerCase().trim()

    return this._scoreCategories(categories, searchTerm, maxResults)
  }

  /**
   * Core scoring logic shared by searchCategories and searchCategoriesWithScores.
   * Uses substring matching + language-agnostic fuzzy prefix matching for plurals.
   */
  private _scoreCategories(
    categories: CategoryResult[],
    searchTerm: string,
    maxResults: number,
  ): Array<{ category: CategoryResult; score: number }> {
    const matches: Array<{ category: CategoryResult; score: number }> = []

    for (const category of categories) {
      let score = 0
      const categoryNameLower = category.name.toLowerCase()

      // Score against name
      score = Math.max(score, this._scoreMatch(searchTerm, categoryNameLower, 1000, 500, 250, 100))

      // Score against aliases
      for (const alias of category.aliases || []) {
        score = Math.max(score, this._scoreMatch(searchTerm, alias.toLowerCase(), 800, 400, 200, 80))
      }

      // Score against tag values
      for (const tagValue of Object.values(category.tags)) {
        const tagLower = (tagValue as string).toLowerCase().replace(/_/g, ' ')
        if (tagLower === searchTerm) {
          score = Math.max(score, 150)
        } else if (tagLower.includes(searchTerm)) {
          score = Math.max(score, 50)
        }
      }

      if (score > 0) {
        score += nameLengthBonus(category)
        matches.push({ category, score })
      }
    }

    return withoutReplacedPresets(matches)
      .sort((a, b) => b.score - a.score)
      .slice(0, maxResults)
  }

  /**
   * Score a query against a target string.
   * Checks exact match, prefix, word boundary, substring, and fuzzy prefix.
   * The fuzzy prefix check handles plurals in any language by checking if
   * one string is a prefix of the other with ≤2 chars difference.
   */
  private _scoreMatch(
    query: string,
    target: string,
    exactScore: number,
    prefixScore: number,
    wordBoundaryScore: number,
    containsScore: number,
  ): number {
    if (target === query) return exactScore
    if (target.startsWith(query)) return prefixScore
    if (target.includes(` ${query}`) || target.includes(`${query} `)) return wordBoundaryScore
    if (target.includes(query)) return containsScore

    // Fuzzy near-match: handles plurals like "restaurants" ↔ "restaurant"
    // without language-specific rules. Scored below exact substring.
    if (isFuzzyNearMatch(query, target)) return Math.round(prefixScore * 0.9)

    return 0
  }

  getCategoryById(
    categoryId: string,
    language: Language = 'en',
  ): CategoryResult | null {
    const categories = this.loadCategories(language)
    return categories.find((cat) => cat.id === categoryId) || null
  }

  /** Place type names keyed by the icon a place is drawn with. */
  getPlaceTypeLabels(language: Language = 'en'): Record<string, string> {
    const categories = this.loadCategories(language)
    let labels = labelCache.get(categories)
    if (!labels) {
      labels = placeTypeLabels(categories)
      labelCache.set(categories, labels)
    }
    return labels
  }

  /**
   * Helper to get preset description from translations
   */
  private getPresetDescription(
    preset: any,
    translationData?: any,
  ): string | undefined {
    // Try to get description from translations
    if (translationData?.description) {
      return translationData.description
    }

    // Fallback: create description from tag info
    const mainTag = Object.entries(preset.tags)[0]
    if (mainTag) {
      const [key, value] = mainTag
      if (value !== '*') {
        return `${key}=${value}`
      }
    }

    return undefined
  }
}

export const categoryService = new CategoryService()
