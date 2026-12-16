import { declaredNames } from './schema-org'
import { facebookPage, hostOf, instagramProfile } from './listing-site'

const MAX_TEXT = 12_000

/** The words a reader sees on the page, plus its description, without markup, scripts or styles. */
export function pageText(html: string): string {
  const description = metaDescription(html)
  const body = decodeEntities(
    html
      .replace(/<(script|style|noscript|svg|template)\b[\s\S]*?<\/\1>/gi, ' ')
      .replace(/<!--[\s\S]*?-->/g, ' ')
      .replace(/<(br|p|div|li|h[1-6]|tr|section|footer|header)\b[^>]*>/gi, '\n')
      .replace(/<[^>]+>/g, ' '),
  )
    .replace(/[ \t\f\v\r]+/g, ' ')
    .replace(/\s*\n\s*/g, '\n')
    .trim()
  return [description, body].filter(Boolean).join('\n').slice(0, MAX_TEXT)
}

/** Script-rendered sites often state their address only here; Instagram puts the bio in the plain one. */
function metaDescription(html: string): string | undefined {
  const texts = [metaContent(html, /^description$/i), metaContent(html, /^og:description$/i)]
  return [...new Set(texts.filter(Boolean))].join('\n') || undefined
}

function metaContent(html: string, key: RegExp): string | undefined {
  for (const [tag] of html.matchAll(/<meta\b[^>]*>/gi)) {
    const named = tag.match(/(?:name|property)\s*=\s*["']([^"']+)["']/i)?.[1]
    if (!named || !key.test(named)) continue
    const text = decodeEntities(attribute(tag, 'content') ?? '').trim()
    if (text) return text
  }
  return undefined
}

export function attribute(tag: string, name: string): string | undefined {
  const match = tag.match(new RegExp(`(?:^|\\s)${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)')`, 'i'))
  return match ? (match[1] ?? match[2]) : undefined
}

const TAGLINE = /\s+[|–—·•:]\s+|\s+-\s+/

/** "Bakery in New York, NY": a title describing the place rather than naming it. */
const WHERE = /\s+in\s+[^,]+,\s*[A-Z]{2}$/

const NOT_A_NAME = /^(?:home|homepage|welcome|logo|menu|main|facebook|instagram(?: photos and videos)?|log in)$/i

/** A social handle after the name: "Homestretch Bar (@homestretchbar)". */
const HANDLE = /\(@[\w.]+\)/g

/** A country or company form a site appends to its name, "La Cabra USA" or "Joe's Pizza LLC", that the place itself isn't called. */
const ENTITY_SUFFIX = /,?\s+(?:USA|US|UK|NYC|Inc\.?|LLC|L\.L\.C\.|Ltd\.?|Corp\.?|GmbH|ApS|AB|AS|BV|SA|S\.A\.|Pty)$/

/**
 * What the site calls itself, most deliberate first: its declared site name, its logo's
 * alt text, then the title. Taglines after a separator come apart into their own candidates.
 */
export function siteNames(html: string): string[] {
  const logos = [...html.matchAll(/<img\b[^>]*>/gi)]
    .map(([tag]) => tag)
    .filter((tag) => /logo/i.test(tag))
    .map((tag) => logoName(decodeEntities(attribute(tag, 'alt') ?? '')))
    // Alt text a site generated rather than wrote: "graphical user interface, text".
    .filter((alt) => /\p{Lu}/u.test(alt))
  const sources = [
    ...declaredNames(html),
    metaContent(html, /^og:site_name$/i),
    ...logos,
    metaContent(html, /^application-name$/i),
    pageTitle(html),
    metaContent(html, /^og:title$/i),
  ]
  const names = sources
    .flatMap((text) => text?.split(TAGLINE) ?? [])
    .map((name) => name.replace(HANDLE, ' ').replace(/\s+/g, ' ').trim().replace(ENTITY_SUFFIX, '').replace(/[,;:]+$|(?<=\p{L}{5})\.$/u, ''))
    .filter((name) => name && name.length <= 60 && !NOT_A_NAME.test(name) && !WHERE.test(name))
  return [...new Set(names)]
}

/** "Cafe Wands logo (ornament-stacked)" and "Logo of Cafe Wands" as "Cafe Wands". */
function logoName(alt: string): string {
  return alt
    .replace(/\([^)]*\)/g, ' ')
    .replace(/^(?:the\s+)?logo\s+(?:of|for)\s+/i, '')
    .replace(/\s+(?:brand\s+)?logo(?:type)?\b.*$/i, '')
    // A logo linking home: "Fairfax Home".
    .replace(/\s+home(?:page)?$/i, '')
    .trim()
}

export function pageTitle(html: string): string | undefined {
  const title = html.match(/<title\b[^>]*>([\s\S]*?)<\/title>/i)?.[1]
  return title ? decodeEntities(title).replace(/\s+/g, ' ').trim() || undefined : undefined
}

function decodeEntities(text: string): string {
  const named: Record<string, string> = {
    amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", nbsp: ' ',
    lsquo: '‘', rsquo: '’', ldquo: '“', rdquo: '”', ndash: '–', mdash: '—', hellip: '…',
  }
  return text.replace(/&(#x[0-9a-f]+|#\d+|[a-z]+);/gi, (entity, code: string) => {
    if (code[0] !== '#') return named[code.toLowerCase()] ?? entity
    const point = code[1] === 'x' || code[1] === 'X' ? parseInt(code.slice(2), 16) : parseInt(code.slice(1), 10)
    return Number.isFinite(point) && point > 0 && point < 0x110000 ? String.fromCodePoint(point) : entity
  })
}

const CONTACT = /contact|location|visit|find-?us|hours|directions|about/i

/** Pages that list addresses, ahead of an about page that may only tell a story. */
const ADDRESS_PAGE = /location|visit|find-?us|hours|directions|contact/i

/** Same-site pages likely to carry the address and hours, best first. */
export function contactLinks(html: string, base: string): string[] {
  const host = hostOf(base)
  const links = new Map<string, number>()
  for (const [, href, label] of html.matchAll(/<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/gi)) {
    const words = `${href} ${label.replace(/<[^>]+>/g, '')}`
    if (!CONTACT.test(words)) continue
    try {
      const url = new URL(href, base)
      if (/^https?:$/.test(url.protocol) && sameSite(hostOf(url.href), host)) {
        url.hash = ''
        if (url.href !== new URL(base).href) {
          links.set(url.href, Math.min(links.get(url.href) ?? 1, ADDRESS_PAGE.test(words) ? 0 : 1))
        }
      }
    } catch {}
  }
  return [...links].sort((a, b) => a[1] - b[1]).map(([url]) => url)
}

function plainText(html: string): string {
  return decodeEntities(html).replace(/\s+/g, ' ').trim()
}

/** One host, or one a subdomain of the other: "locations.princestreetpizza.com" and "princestreetpizza.com". */
function sameSite(a: string | undefined, b: string | undefined): boolean {
  return !!a && !!b && (a === b || a.endsWith(`.${b}`) || b.endsWith(`.${a}`))
}

/** Every same-site link with its visible text, for picking one location's own page. */
export function siteLinks(html: string, base: string): { url: string; label: string }[] {
  const host = hostOf(base)
  const links = new Map<string, string>()
  for (const [tag, href, inner] of html.matchAll(/<a\b[^>]*href\s*=\s*["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/gi)) {
    try {
      const url = new URL(decodeEntities(href).replace(/[&?]+$/, ''), base)
      url.hash = ''
      if (!/^https?:$/.test(url.protocol) || !sameSite(hostOf(url.href), host) || links.get(url.href)) continue
      const label = plainText(inner.replace(/<[^>]+>/g, ' ')) || plainText(attribute(tag, 'aria-label') ?? '')
      links.set(url.href, label || links.get(url.href) || '')
    } catch {}
  }
  return [...links].map(([url, label]) => ({ url, label }))
}

const PROFILES = { 'contact:facebook': facebookPage, 'contact:instagram': instagramProfile }

/** The business's own social profiles its page links to, when it links just one on each network. */
export function socialProfiles(html: string): Record<string, string> {
  const hrefs = [...html.matchAll(/<a\b[^>]*href\s*=\s*["']([^"']+)["']/gi)].map(([, href]) => href)
  return Object.fromEntries(
    Object.entries(PROFILES).flatMap(([key, profile]) => {
      const found = new Set(hrefs.map(profile).filter(Boolean))
      return found.size === 1 ? [[key, [...found][0]!]] : []
    }),
  )
}
