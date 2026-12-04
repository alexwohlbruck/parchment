/**
 * App components the embed can show on their own, for the marketing page.
 *
 * Each file in `showcase/` is one entry, named after the file: a real
 * component from the app, rendered with fixture data — so when the app's UI
 * changes, the page that frames it changes with it. Fixtures are typed
 * against the components' own props: if a component's shape changes, its
 * showcase stops compiling, which is the cue to update the fixture rather
 * than let the showcase drift.
 *
 * Interactivity is real wherever it is local: sliders, toggles, choosing a
 * tool or a departure. Nothing here can reach an account; the embed is signed
 * out and its storage is in memory.
 *
 * `?view=component&name=<file name>` renders one. One file per entry, so
 * adding a showcase never means editing a shared list.
 */
import type { Component } from 'vue'

export interface ShowcaseEntry {
  /**
   * Returns the render function. Called once per page, so local state
   * (v-model values, selections) can live in its closure.
   */
  render: () => Component
}

// Lazy, one chunk per showcase: a frame showing one component loads that
// component's code, not every showcase's (nor the map's).
const modules = import.meta.glob<{ default: ShowcaseEntry }>('./showcase/*.ts')

const loaders: Record<string, () => Promise<{ default: ShowcaseEntry }>> = Object.fromEntries(
  Object.entries(modules).map(([path, load]) => [path.replace(/^.*\/(.*)\.ts$/, '$1'), load]),
)

/** The showcase named `name`, or null if there is none. */
export async function loadShowcase(name: string): Promise<ShowcaseEntry | null> {
  const load = loaders[name]
  return load ? (await load()).default : null
}
