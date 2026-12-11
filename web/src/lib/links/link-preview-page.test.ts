import { describe, expect, it } from 'vitest'

import { isPreviewCrawler, withPreviewMeta } from './link-preview-page'

describe('link preview page', () => {
  it('recognises the crawlers that draw previews, not browsers', () => {
    expect(isPreviewCrawler('facebookexternalhit/1.1 Facebot Twitterbot/1.0')).toBe(true)
    expect(isPreviewCrawler('Slackbot-LinkExpanding 1.0 (+https://api.slack.com/robots)')).toBe(true)
    expect(isPreviewCrawler('Mozilla/5.0 (compatible; Discordbot/2.0; +https://discordapp.com)')).toBe(true)
    expect(isPreviewCrawler('Mozilla/5.0 (iPhone; CPU iPhone OS 18_0 like Mac OS X) AppleWebKit/605.1.15 Safari/604.1')).toBe(false)
    expect(isPreviewCrawler(null)).toBe(false)
  })

  it('replaces the shell’s title with the card', () => {
    const page = '<html><head><meta charset="UTF-8" />\n<title>Parchment</title>\n</head><body></body></html>'
    const out = withPreviewMeta(page, '<title>Coffee</title>\n<meta property="og:title" content="Coffee" />')
    expect(out.match(/<title>/g)).toHaveLength(1)
    expect(out).toContain('<title>Coffee</title>\n<meta property="og:title" content="Coffee" />\n</head>')
  })

  it('leaves a page without a head alone', () => {
    expect(withPreviewMeta('not html', '<title>x</title>')).toBe('not html')
  })
})
