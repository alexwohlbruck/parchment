import { defineStore } from 'pinia'
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { fetchCategories } from '@/services/search/categories.service'
import { CategoryResult } from '@/types/search.types'
import { useAppDataCache } from '@/lib/storage/app-data-cache'
import { withoutReplacedPresets } from '@server/lib/category/place-groups'
import { scoreCategory } from '@/lib/search/category-score'
import type { AccountScope } from '@/types/account-scope.types'

// Bump when CategoryResult schema changes
const SCHEMA_VERSION = 5

export const useCategoryStore = defineStore('category', () => {
  const { locale } = useI18n()

  const loading = ref(false)
  const error = ref<string | null>(null)
  const categoriesByLanguage = ref<Record<string, CategoryResult[]>>({})

  const currentLanguageCategories = computed(
    () => categoriesByLanguage.value[locale.value] || [],
  )

  function getCache(language: string) {
    return useAppDataCache<CategoryResult[]>(`parchment-categories-${language}`, {
      schemaVersion: SCHEMA_VERSION,
      maxAgeHours: 24,
    })
  }

  /**
   * Load categories from cache or API for the current locale
   */
  async function loadCategories(forceRefresh = false): Promise<CategoryResult[]> {
    const lang = locale.value
    const cache = getCache(lang)

    // Return in-memory copy if already loaded this session
    if (!forceRefresh && categoriesByLanguage.value[lang]?.length) {
      return categoriesByLanguage.value[lang]
    }

    // Return cached copy if still fresh
    if (!forceRefresh && !cache.isStale()) {
      const cached = cache.get()
      if (cached?.length) {
        categoriesByLanguage.value[lang] = cached
        return cached
      }
    }

    loading.value = true
    error.value = null

    try {
      const categories = await fetchCategories()
      cache.set(categories)
      categoriesByLanguage.value[lang] = categories
      return categories
    } catch (err) {
      console.error('Error loading categories:', err)
      error.value = err instanceof Error ? err.message : 'Failed to load categories'
      return []
    } finally {
      loading.value = false
    }
  }

  function searchCategories(query: string, maxResults = 10): CategoryResult[] {
    if (!query || query.trim().length === 0) return []

    const scored: Array<{ category: CategoryResult; score: number }> = []

    for (const category of currentLanguageCategories.value) {
      const score = scoreCategory(category, query)
      if (score > 0) scored.push({ category, score })
    }

    return withoutReplacedPresets(scored)
      .sort((a, b) => b.score - a.score)
      .slice(0, maxResults)
      .map((m) => m.category)
  }

  function getCategoryById(categoryId: string): CategoryResult | undefined {
    return currentLanguageCategories.value.find(cat => cat.id === categoryId)
  }

  function clearCache(language?: string): void {
    if (language) {
      getCache(language).clear()
      delete categoriesByLanguage.value[language]
    } else {
      // Clear all language caches
      Object.keys(categoriesByLanguage.value).forEach(lang => getCache(lang).clear())
      categoriesByLanguage.value = {}
    }
  }

  function init(): Promise<CategoryResult[]> {
    return loadCategories()
  }

  return {
    loading,
    error,
    currentLanguageCategories,

    loadCategories,
    searchCategories,
    getCategoryById,
    clearCache,
    init,
  }
})

export const categoryAccountScope: AccountScope = {
  storeId: useCategoryStore.$id,
  clear: () => useCategoryStore().clearCache(),
}
