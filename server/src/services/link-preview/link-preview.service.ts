import { SOURCE } from '../../constants/sources'
import type { Language, TranslateFn } from '../../lib/i18n/i18n.types'
import {
  formatCoordinates,
  formatDistance,
  formatDuration,
  previewTarget,
  type LinkCard,
  type PreviewTarget,
} from '../../lib/links/link-preview'
import * as collectionPublicLinkService from '../library/collection-public-link.service'
import * as routesService from '../library/routes.service'
import * as canvasesService from '../library/canvases.service'
import { lookupPlaceById } from '../place/place-lookup.service'

type CardText = Pick<LinkCard, 'title' | 'description'>

const ICON_PATH = '/icons/pwa-512.png'

/** The card for a page's text when nothing else is known, or the item is private. */
function generic(t: TranslateFn, shared: boolean): CardText {
  return shared
    ? { title: t('linkPreview.private.title'), description: t('linkPreview.private.description') }
    : { title: t('linkPreview.app.title'), description: t('linkPreview.app.description') }
}

async function cardText(target: PreviewTarget, t: TranslateFn, language: Language): Promise<CardText> {
  switch (target.kind) {
    case 'point':
      return {
        title: target.name ?? t('linkPreview.droppedPin'),
        description: formatCoordinates(target.lat, target.lng),
      }
    case 'place': {
      // OSM lookups go to our own geospatial engine, so a crawler costs no paid quota.
      const place = await lookupPlaceById(SOURCE.OSM, target.osmId, { language })
      const name = place?.name?.value
      if (!name) return generic(t, true)
      return { title: name, description: place.address?.value?.formatted ?? t('linkPreview.place') }
    }
    case 'directions':
      return {
        title: target.to ? t('linkPreview.directionsTo', { place: target.to }) : t('linkPreview.directions'),
        description:
          target.from && target.to
            ? t('linkPreview.fromTo', { from: target.from, to: target.to })
            : t('linkPreview.app.description'),
      }
    case 'collection': {
      const view = await collectionPublicLinkService.getPublicCollectionByToken(target.token)
      if (!view?.collection.name) return generic(t, true)
      return { title: view.collection.name, description: view.collection.description || t('linkPreview.collection') }
    }
    case 'route': {
      const route = await routesService.getPublicRouteByToken(target.token)
      if (!route) return generic(t, true)
      const summary =
        route.distance && route.duration
          ? `${formatDistance(route.distance, language === 'en-US' || language === 'en')} · ${formatDuration(route.duration)}`
          : t('linkPreview.route')
      return { title: route.body?.name || t('linkPreview.route'), description: summary }
    }
    case 'canvas': {
      const canvas = await canvasesService.getPublicCanvasByToken(target.token)
      if (!canvas?.name) return generic(t, true)
      return { title: canvas.name, description: canvas.description || t('linkPreview.canvas') }
    }
    case 'app':
      return generic(t, false)
  }
}

/** The preview card for a link to the web app: its page's title, a line about it, and the app's icon. */
export async function linkCard(url: URL, t: TranslateFn, language: Language): Promise<LinkCard> {
  const text = await cardText(previewTarget(`${url.pathname}${url.search}`), t, language)
  return { ...text, url: url.href, image: new URL(ICON_PATH, url.origin).href }
}
