import { categoryService } from '../search/category.service'
import { ALONG_ROUTE_CATEGORIES, ALONG_ROUTE_LABELS, type AlongRouteCategoryId } from '../../lib/directions/along-route-categories'
import { translate } from '../../lib/i18n/translate'
import type { Language } from '../../lib/i18n/i18n.types'
import type { AlongRouteCategories } from '../../types/route-search.types'

/** The categories offered for searching ahead, by way of travelling, named in `language`. */
export function alongRouteCategories(language: Language): AlongRouteCategories {
  const t = translate(language)
  const resolve = (ids: AlongRouteCategoryId[]) =>
    ids.flatMap((id) => {
      const category = categoryService.getCategoryById(id, language)
      return category ? [{ ...category, shortName: t(`alongRoute.${ALONG_ROUTE_LABELS[id]}`) }] : []
    })
  return {
    driving: resolve(ALONG_ROUTE_CATEGORIES.driving),
    cycling: resolve(ALONG_ROUTE_CATEGORIES.cycling),
    walking: resolve(ALONG_ROUTE_CATEGORIES.walking),
  }
}
