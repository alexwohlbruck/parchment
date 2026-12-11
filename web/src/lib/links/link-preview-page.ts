/** Splices a server-rendered link preview card into the app shell, for the crawlers that draw link previews. */

const PREVIEW_CRAWLERS =
  /facebookexternalhit|facebot|twitterbot|slackbot|slack-imgproxy|discordbot|whatsapp|linkedinbot|telegrambot|skypeuripreview|applebot|redditbot|pinterest|mastodon|bluesky|cardyb|embedly|vkshare|googlebot|bingbot|duckduckbot|iframely|snapchat/i

export function isPreviewCrawler(userAgent: string | null): boolean {
  return userAgent !== null && PREVIEW_CRAWLERS.test(userAgent)
}

/** The page with its own `<title>` replaced by the card's tags; unchanged when it has no `<head>`. */
export function withPreviewMeta(page: string, meta: string): string {
  if (!page.includes('</head>')) return page
  return page.replace(/<title>[\s\S]*?<\/title>/i, '').replace('</head>', `${meta}\n</head>`)
}
