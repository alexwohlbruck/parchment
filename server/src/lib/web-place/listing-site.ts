/** Sites that list other people's businesses. Their data is copyrighted, so it never seeds an OSM edit. */
const LISTING_SITES = new Set([
  'agoda', 'airbnb', 'allmenus', 'angi', 'apple', 'bbb', 'beyondmenu', 'bing', 'birdeye',
  'booking', 'booksy', 'chamberofcommerce', 'chownow', 'doordash', 'eater', 'expedia',
  'exploretock', 'facebook', 'fb', 'foursquare', 'fresha', 'google', 'groupon', 'grubhub',
  'healthgrades', 'homeadvisor', 'houzz', 'instagram', 'kayak', 'linkedin', 'manta',
  'mapquest', 'menufy', 'menupix', 'mindbody', 'nextdoor', 'opentable', 'postmates',
  'restaurantguru', 'resy', 'seamless', 'sevenrooms', 'sirved', 'styleseat', 'thumbtack',
  'tiktok', 'timeout', 'toasttab', 'tock', 'tripadvisor', 'trivago', 'twitter', 'ubereats',
  'vagaro', 'wanderlog', 'waze', 'wikipedia', 'yahoo', 'yellowpages', 'yelp', 'zocdoc',
  'zomato',
])

const LISTING_HOSTS = new Set(['x.com', 'hotels.com', 'goo.gl', 'maps.app.goo.gl'])

/** True when the url belongs to a directory, review, booking, delivery or social site. */
export function isListingSite(url: string): boolean {
  const host = hostOf(url)
  if (!host) return true
  if (socialPage(url)) return false
  if (LISTING_HOSTS.has(host)) return true
  return host.split('.').slice(0, -1).some((label) => LISTING_SITES.has(label))
}

const NOT_A_PAGE = /^(?:groups|events|marketplace|search|watch|places|login|share|sharer|hashtag|reel|story|photo|people|help|policies|business)$/i

/**
 * A business's own Facebook page, as its canonical url: what the business says of itself,
 * which is all a business without a website publishes. Facebook's directories and searches aren't pages.
 */
export function facebookPage(url: string): string | undefined {
  try {
    const { hostname, pathname, searchParams } = new URL(url)
    if (!/^(?:(?:www|m|web)\.)?facebook\.com$/i.test(hostname)) return undefined
    const parts = pathname.split('/').filter(Boolean)
    if (parts[0] === 'profile.php') {
      const id = searchParams.get('id')
      return id && /^\d+$/.test(id) ? `https://www.facebook.com/profile.php?id=${id}` : undefined
    }
    // "/p/Name-123", "/pages/Name/123" and "/people/Name/123" name a page across several segments.
    const segments = { p: 2, pages: 3, people: 3 }[parts[0]] ?? 1
    const page = parts.slice(0, segments)
    if (page.length < segments || (segments === 1 && NOT_A_PAGE.test(page[0]))) return undefined
    return `https://www.facebook.com/${page.join('/')}`
  } catch {
    return undefined
  }
}

const NOT_A_PROFILE = /^(?:p|reel|reels|explore|stories|accounts|direct|tv|about|legal)$/i

/** A business's own Instagram profile, as its canonical url. Posts, reels and explore pages aren't profiles. */
export function instagramProfile(url: string): string | undefined {
  try {
    const { hostname, pathname } = new URL(url)
    if (!/^(?:www\.)?instagram\.com$/i.test(hostname)) return undefined
    const handle = pathname.split('/').filter(Boolean)[0]
    if (!handle || !/^[\w.]+$/.test(handle) || NOT_A_PROFILE.test(handle)) return undefined
    return `https://www.instagram.com/${handle}`
  } catch {
    return undefined
  }
}

/** A social site's sign-in page, which it serves in place of a profile to visitors it doesn't trust. */
export function isSignInWall(url: string): boolean {
  try {
    const { hostname, pathname } = new URL(url)
    return /(?:^|\.)(?:instagram|facebook)\.com$/i.test(hostname) && /^\/(?:accounts\/)?login\b/i.test(pathname)
  } catch {
    return false
  }
}

/** The business's own Facebook page or Instagram profile. */
export function socialPage(url: string): string | undefined {
  return facebookPage(url) ?? instagramProfile(url)
}

export function hostOf(url: string): string | undefined {
  try {
    return new URL(url).hostname.toLowerCase().replace(/^www\./, '')
  } catch {
    return undefined
  }
}
