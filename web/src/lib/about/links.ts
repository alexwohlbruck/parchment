import links from './credits/links.json'

export interface AboutLink {
  name: string
  url: string
}

export const POWERED_BY: readonly AboutLink[] = links.poweredBy
export const CONTRIBUTE_URL = links.contribute
export const SOCIAL_LINKS: readonly (AboutLink & { id: string })[] = links.social
export const AUTHOR: AboutLink = links.author
