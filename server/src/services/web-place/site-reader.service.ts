import { parseJson, parseModelBusiness } from '../../lib/web-place/model-reply'
import { inArea } from '../../lib/web-place/user-address'
import axios from 'axios'
import sharp from 'sharp'
import { distance } from '@turf/turf'
import { logError, logger } from '../../lib/logger'
import {
  assertPublicUrl,
  outboundRequestConfig,
} from '../../lib/outbound-fetch'
import { getPresetById, matchTags } from '../../lib/osm/osm-presets'
import {
  readSiteBusinesses,
  type SiteBusiness,
} from '../../lib/web-place/schema-org'
import {
  categoryTags,
  hasCategory,
  splitStreet,
} from '../../lib/web-place/business-tags'
import {
  unbundlePage,
  type BundledAsset,
} from '../../lib/web-place/bundled-page'
import { addressImages } from '../../lib/web-place/site-images'
import {
  businessPresetIds,
  checkClaims,
  presetFieldSpecs,
  type Claim,
  type FieldSpec,
} from '../../lib/web-place/preset-schema'
import { contactLinks, pageText, siteLinks, siteNames } from '../../lib/web-place/html-text'
import { sameName, typedName } from '../../lib/web-place/name-match'
import { hostOf, isListingSite, isSignInWall, socialPage } from '../../lib/web-place/listing-site'
import type { ChatMessage } from '../../types/language-model.types'
import type { LatLng } from '../../types/ask.types'
import type { WebPlaceOptions } from './web-place.service'

const FETCH_TIMEOUT_MS = 8000

const MAX_REDIRECTS = 4

const MAX_CONTACT_PAGES = 2

const MAX_BRANCH_LINKS = 300

const LOCATIONS_PAGE = /locations?|stores?|cafes|shops|visit|find-?us/i

/** Reasoning models spend most of these thinking before they answer. */
export const SITE_TOKENS = 2500

const READ_TOKENS = 3000

const FIELD_TOKENS = 4000

const IMAGE_TOKENS = 1000

const MAX_IMAGE_BYTES = 5_000_000

const IMAGE_SIDE_PX = 1000

interface Page {
  url: string
  html: string
  /** Images a bundled page carries inline, by the ids its markup uses. */
  assets?: Map<string, BundledAsset>
}

/** The page couldn't be opened: null. Otherwise the business it describes, if any. */
export async function readSite(
  website: string,
  query: string,
  options: WebPlaceOptions,
  seen: (business: SiteBusiness, url: string, names: string[]) => void = () => {},
) {
  const social = socialPage(website)
  options.progress?.('read', social?.replace(/^https:\/\/www\./, '') ?? hostOf(website) ?? website)
  const home = await fetchPage(website, options.signal)
  if (!home) return null
  const pages = [home]
  const names = siteNames(home.html)
  const show = (found: SiteBusiness | undefined) => found && seen(found, home.url, names)
  let business = pickBusiness(readSiteBusinesses(home.html), query, options.near)
  // A social page's own links lead around the platform, not the business.
  const links = social ? [] : contactLinks(home.html, home.url)
  for (const link of links.slice(0, MAX_CONTACT_PAGES)) {
    if (business?.address) break
    const page = await fetchPage(link, options.signal)
    if (!page) continue
    pages.push(page)
    business = pickBusiness(readSiteBusinesses(page.html), query, options.near) ?? business
  }
  const text = pagesText(pages)
  show(business)
  if (!business || !hasCategory(business)) {
    options.progress?.('classify')
    const read = await readWithModel(text, query, options)
    business = business && read ? { ...business, preset: read.preset } : (business ?? read ?? undefined)
  }
  show(business)
  if (business && !social && !options.address && !inArea(business, query)) {
    const branch = await readBranchPage(pages, query, options)
    if (branch?.address?.street) business = { ...branch, preset: branch.preset ?? business.preset }
  }
  if (business && !social && !business.address?.street && !options.address) {
    const address = await readImageAddress(pages, options)
    if (address) business = { ...business, address, addressFrom: 'image' }
  }
  show(business)
  if (business) business = await readFields(business, text, options)
  show(business)
  return { business, url: home.url, names }
}

function pickBusiness(found: SiteBusiness[], query: string, near: LatLng): SiteBusiness | undefined {
  const name = query.split(',')[0].trim()
  const named = found.filter((business) => typedName(name, business.name))
  const candidates = named.length ? named : found
  const there = candidates.filter((business) => inArea(business, query))
  const pool = there.length ? there : candidates
  const km = (business: SiteBusiness) =>
    business.geo
      ? distance([near.lng, near.lat], [business.geo.lng, business.geo.lat], { units: 'kilometers' })
      : Infinity
  return [...pool].sort((a, b) => km(a) - km(b))[0]
}

async function fetchPage(start: string, signal?: AbortSignal): Promise<Page | null> {
  let url = start.startsWith('http') ? start : `https://${start}`
  try {
    for (let hop = 0; hop <= MAX_REDIRECTS; hop++) {
      if (!/^https?:$/.test(new URL(url).protocol)) return null
      await assertPublicUrl(url)
      const response = await axios.get<string>(url, {
        ...outboundRequestConfig,
        timeout: FETCH_TIMEOUT_MS,
        responseType: 'text',
        validateStatus: (code) => code < 400,
        headers: { Accept: 'text/html', 'User-Agent': 'Mozilla/5.0 (compatible; Parchment)' },
        signal,
      })
      const location = response.headers.location
      if (response.status >= 300 && location) {
        url = new URL(location, url).href
        if (isSignInWall(url)) return null
        continue
      }
      const type = String(response.headers['content-type'] ?? '')
      if (!type.includes('html')) return null
      const html = String(response.data)
      const bundled = unbundlePage(html)
      return bundled ? { url, ...bundled } : { url, html }
    }
  } catch (error) {
    if (!axios.isCancel(error)) logError('Failed to read a business website', error, { url })
  }
  return null
}

const PRESS_BRIEF =
  "Find news articles or local guides that give this business's street address. Reply with only their URLs, one per line, newest first. Never the business's own pages, social media, maps, directories, review, booking or delivery pages. Reply NONE if none give one. A place after a comma is where the business is."

const MAX_ARTICLES = 3

/** The business as an article about it describes it, for when its own pages give no street address. */
export async function readPress(query: string, options: WebPlaceOptions): Promise<{ business: SiteBusiness; url: string } | null> {
  if (!options.model) return null
  options.progress?.('press', query)
  const { message } = await options.model.complete({
    messages: [
      { role: 'system', content: PRESS_BRIEF },
      { role: 'user', content: query },
    ],
    webSearch: { maxResults: 5 },
    maxTokens: SITE_TOKENS,
    signal: options.signal,
  })
  const articles = [
    ...new Set([...(message.content ?? '').matchAll(/https?:\/\/[^\s"'<>)\]]+/g)].map(([url]) => url.replace(/[.,;]+$/, ''))),
  ]
    .filter((url) => !isListingSite(url) && !socialPage(url))
    .slice(0, MAX_ARTICLES)
  const name = query.split(',')[0].trim()
  for (const url of articles) {
    const page = await fetchPage(url, options.signal)
    if (!page) continue
    options.progress?.('press', hostOf(page.url))
    const business = await readWithModel(pagesText([page]), query, options)
    if (business?.address?.street && !business.closed && typedName(name, business.name)) return { business, url: page.url }
  }
  return null
}

const READ_BRIEF = `Read this business's own web pages and reply with one JSON object only:
{"name","branch","preset","street","city","region","postcode","country","phone","email","opening_hours","hours_quote","closed","opens_soon"}
- When the pages list several locations, describe only the one being looked for: the one its neighbourhood or city names, else the nearest to where it was searched. Its street, hours and phone must all be that location's. If the search names a neighbourhood or city and no location on the pages is there, street is null.
- name: the business's name without the location, e.g. "La Cabra"
- branch: that location's own name when the pages list several, e.g. "Chelsea"; null when there is only one
- preset: the OpenStreetMap preset that fits it best, copied exactly from the list below, or null if none fits
- street: house number and street as the page writes them, e.g. "123 Main Street"
- country: ISO 3166 two-letter code
- opening_hours: OpenStreetMap opening_hours syntax, e.g. "Mo-Fr 09:00-17:00; Sa 10:00-14:00". A later rule replaces earlier ones for its days, so give a day with two sittings both ranges in one rule: "We-Sa 08:30-15:30,17:30-22:00"
- hours_quote: the exact words on the page the hours come from
- closed: true only if the pages say it has closed for good
- opens_soon: true only if the pages say it hasn't opened yet, e.g. "coming soon" or "opening this fall"
Copy only what the pages state; null for anything they don't. Never fill a value in from what is typical for this kind of place.
Presets: `

async function readWithModel(text: string, query: string, { model, near, signal }: WebPlaceOptions): Promise<SiteBusiness | null> {
  if (!model) return null
  const wanted = `Looking for: ${query}, searched near ${near.lat.toFixed(4)}, ${near.lng.toFixed(4)}`
  const { message } = await model.complete({
    messages: [
      { role: 'system', content: READ_BRIEF + businessPresetIds().join(' ') },
      { role: 'user', content: `${wanted}\n\n${text}` },
    ],
    maxTokens: READ_TOKENS,
    signal,
  })
  return parseModelBusiness(message.content ?? '', text)
}

const BRANCH_BRIEF = `These are the links on a business's website. Reply with only the URL of the page for the one location being looked for: the one in the area the search names, else the nearest to where it was searched. Reply NONE if no link is a single location's own page.`

/** The page of the one location the search names, when the pages read so far only list the locations. */
async function readBranchPage(pages: Page[], query: string, options: WebPlaceOptions): Promise<SiteBusiness | null> {
  if (!options.model) return null
  const read = new Set(pages.map((page) => page.url))
  const directory = contactLinks(pages[0].html, pages[0].url).find((url) => !read.has(url) && LOCATIONS_PAGE.test(url))
  const listed = directory && (await fetchPage(directory, options.signal))
  if (listed) {
    pages.push(listed)
    read.add(listed.url)
  }
  // A locations page lists its branches; the homepage mostly links to everything else.
  const links = [...pages]
    .reverse()
    .flatMap((page) => siteLinks(page.html, page.url))
    .filter((link, index, all) => !read.has(link.url) && all.findIndex((other) => other.url === link.url) === index)
    .slice(0, MAX_BRANCH_LINKS)
  if (!links.length) return null
  try {
    const { message } = await options.model.complete({
      messages: [
        { role: 'system', content: BRANCH_BRIEF },
        {
          role: 'user',
          content: `Looking for: ${query}, searched near ${options.near.lat.toFixed(4)}, ${options.near.lng.toFixed(4)}\n\n${links.map((link) => `${link.url} ${link.label}`).join('\n')}`,
        },
      ],
      maxTokens: SITE_TOKENS,
      signal: options.signal,
    })
    const url = message.content?.match(/https?:\/\/\S+/)?.[0]
    const chosen = url && links.find((link) => link.url === url.replace(/[)>.,]+$/, ''))
    if (!chosen) return null
    options.progress?.('read', chosen.url.replace(/^https?:\/\/(?:www\.)?/, '').replace(/\/$/, ''))
    const page = await fetchPage(chosen.url, options.signal)
    if (!page) return null
    pages.push(page)
    return readWithModel(pagesText([page]), query, options)
  } catch (error) {
    if (!options.signal?.aborted) logError('Failed to pick a location’s page', error)
    return null
  }
}

const IMAGE_BRIEF = `These images are from a business's own website. If one shows the business's street address, reply with one JSON object only, copying exactly what the image shows:
{"street","city","region","postcode"}, e.g. {"street":"215 Union St","city":"Brooklyn","region":null,"postcode":null}
If none shows a street address, reply {"street":null}. Never guess one.`

/** An address the site shows only in its logo or other images, read by a model that can see them. */
async function readImageAddress(pages: Page[], options: WebPlaceOptions): Promise<SiteBusiness['address'] | undefined> {
  if (!options.model) return undefined
  const sources = pages.flatMap((page) => addressImages(page.html).map((src) => ({ src, page }))).slice(0, 2)
  if (!sources.length) return undefined
  options.progress?.('images', sources.length === 1 ? '1 image' : `${sources.length} images`)
  const images = (await Promise.all(sources.map(({ src, page }) => imageDataUrl(src, page, options.signal)))).filter(
    (url): url is string => !!url,
  )
  if (!images.length) return undefined
  try {
    const { message } = await options.model.complete({
      messages: [
        {
          role: 'user',
          content: [
            { type: 'text', text: IMAGE_BRIEF },
            ...images.map((url) => ({ type: 'image_url' as const, image_url: { url } })),
          ],
        },
      ],
      maxTokens: IMAGE_TOKENS,
      signal: options.signal,
    })
    const data = parseJson(message.content ?? '')
    const text = (key: string) => (typeof data?.[key] === 'string' && data[key].trim() ? data[key].trim() : undefined)
    const street = text('street')
    if (!street || !splitStreet(street)['addr:housenumber']) return undefined
    return { street, locality: text('city'), region: text('region'), postalCode: text('postcode') }
  } catch (error) {
    // Models that can't read images refuse the request; the lookup carries on without them.
    if (!axios.isCancel(error)) logger.debug(`Reading a site's images failed: ${String(error)}`)
    return undefined
  }
}

async function imageDataUrl(src: string, page: Page, signal?: AbortSignal): Promise<string | null> {
  try {
    const bytes = page.assets?.get(src)?.bytes ?? (await fetchImage(new URL(src, page.url).href, signal))
    if (!bytes) return null
    const png = await sharp(bytes)
      .resize({ width: IMAGE_SIDE_PX, height: IMAGE_SIDE_PX, fit: 'inside', withoutEnlargement: true })
      .png()
      .toBuffer()
    return `data:image/png;base64,${png.toString('base64')}`
  } catch {
    return null
  }
}

async function fetchImage(url: string, signal?: AbortSignal): Promise<Buffer | null> {
  if (!/^https?:$/.test(new URL(url).protocol)) return null
  await assertPublicUrl(url)
  const response = await axios.get<ArrayBuffer>(url, {
    ...outboundRequestConfig,
    timeout: FETCH_TIMEOUT_MS,
    responseType: 'arraybuffer',
    maxContentLength: MAX_IMAGE_BYTES,
    headers: { 'User-Agent': 'Mozilla/5.0 (compatible; Parchment)' },
    signal,
  })
  return String(response.headers['content-type'] ?? '').startsWith('image/') ? Buffer.from(response.data) : null
}

function pagesText(pages: Page[]): string {
  return pages.map((page) => `${page.url}\n${pageText(page.html)}`).join('\n\n---\n\n')
}

const FIELD_HINTS: Record<string, string> = {
  multiCombo: 'each value becomes <key><value>=yes, several separated by ;',
  semiCombo: 'several separated by ;',
  number: 'a number',
  text: 'words exactly as the page writes them',
}

function fieldsBrief(preset: string, specs: FieldSpec[]): string {
  const lines = specs.map(({ key, type, label, options }) => {
    const how = FIELD_HINTS[type]?.replace('<key>', key) ?? 'one value'
    return `${key} (${label}; ${how})${options ? `: ${options.join(', ')}` : ''}`
  })
  return `You are tagging a ${getPresetById(preset)?.name ?? preset} (${preset}) for OpenStreetMap from the business's own web pages.
Answer every field below, in one JSON object keyed by field key. Each answer is null, or {"value": ..., "quote": ...}:
- value: one of the listed options where options are given; snake_case otherwise
- quote: the exact words copied from the pages that state it
Null unless the pages say it outright. Never answer from what is typical for this kind of place.
${lines.join('\n')}`
}

/** "Restaurant · cuisine, reservations": the kind of place, and which of its details the website gave. */
function fieldsSummary(preset: string, specs: FieldSpec[], tags: Record<string, string>): string {
  const found = specs
    .filter(({ key }) => Object.keys(tags).some((tag) => tag === key || (key.endsWith(':') && tag.startsWith(key))))
    .map(({ label }) => label.toLowerCase())
  return found.length ? `${preset} · ${found.join(', ')}` : preset
}

/** Fills the preset's other fields from the pages, keeping only what the schema allows and the pages quote. */
async function readFields(business: SiteBusiness, text: string, { model, signal, progress }: WebPlaceOptions): Promise<SiteBusiness> {
  const category = categoryTags(business)
  const preset = business.preset ?? (category && matchTags(category, 'point')?.preset.id)
  const specs = preset ? presetFieldSpecs(preset) : []
  if (!model || !preset || !specs.length) return business
  const presetName = getPresetById(preset)?.name ?? preset
  progress?.('fields', presetName)
  try {
    const messages: ChatMessage[] = [
      { role: 'system', content: fieldsBrief(preset, specs) },
      { role: 'user', content: text },
    ]
    const ask = async () => {
      const { message } = await model.complete({ messages, maxTokens: FIELD_TOKENS, signal })
      messages.push({ role: 'assistant', content: message.content })
      return parseJson(message.content ?? '') ?? {}
    }
    const claims = await ask()
    const skipped = specs.filter(({ key }) => !(key in claims)).map(({ key }) => key)
    if (skipped.length) {
      messages.push({ role: 'user', content: `You skipped ${skipped.join(', ')}. Answer each of them the same way.` })
      Object.assign(claims, await ask())
    }
    const { tags, rejected } = checkClaims(claims as Record<string, Claim | null>, specs, text)
    if (tags.operator && sameName(tags.operator, business.name)) {
      delete tags.operator
      rejected.push({ key: 'operator', reason: 'just its own name' })
    }
    if (rejected.length) logger.debug({ preset, rejected }, '[web-place] dropped fields the schema or pages do not bear out')
    progress?.('fields', fieldsSummary(presetName, specs, tags))
    return { ...business, tags }
  } catch (error) {
    if (!signal?.aborted) logError('Failed to read a business’s fields', error)
    return business
  }
}
