import groups from './credits/open-source.json'

export interface OpenSourceProject {
  name: string
  url: string
  /** SPDX expression, when the project has a single licence. */
  license?: string
}

export interface OpenSourceGroup {
  /** Product name, or `null` for open data, whose label is translated. */
  name: string | null
  /** Only the apps named here list the group; shared with the native apps, which bundle the JSON. */
  platforms?: readonly string[]
  projects: readonly OpenSourceProject[]
}

export const OPEN_SOURCE: readonly OpenSourceGroup[] = (groups as OpenSourceGroup[]).filter(
  group => !group.platforms || group.platforms.includes('web'),
)

/** Distinct projects across every group; shared ones count once. */
export function openSourceCount(groups: readonly OpenSourceGroup[] = OPEN_SOURCE): number {
  return new Set(groups.flatMap(group => group.projects.map(p => p.url))).size
}
