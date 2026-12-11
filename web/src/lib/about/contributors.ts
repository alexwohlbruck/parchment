import contributors from './credits/contributors.json'

interface Contributor {
  name: string
  /** i18n key describing what they contributed. */
  creditKey: string
}

export const CONTRIBUTORS: readonly Contributor[] = contributors
