# 30 · Tile status

The dashboard's tiles say when something is still going on behind them: an offline map saving, a question Ask is still answering, location being shared or recorded, changes waiting to sync. Web, iOS and Android share one model, so a tile says the same thing in the same words on all three.

It clones:

- `web/src/lib/dashboard/tile-status.ts`: the model, pure, with its tests
- `web/src/composables/dashboard/useTileStatuses.ts`: reads the stores
- `web/src/components/dashboard/DashboardTile.vue` and `TileStatusIndicator.vue`

## Model

A tile has at most one status:

| Field | Meaning |
|---|---|
| `indicator` | `progress` (a ring at `percent`), `spinner`, `live` (a pulse), `dot` (something new), or `none` (text only) |
| `text` | an i18n key, with an optional plural `count` and `params` |
| `error` | the text shows in the error colour |
| `percent` | 0–100, for `progress` |

A tile with no status looks as it did before: the title, and the library tiles' item count under it.

## Statuses

Each comes from state the app already tracks. Nothing new is fetched or stored beyond Ask's unseen marker.

| Tile | When | Indicator | Text |
|---|---|---|---|
| Offline maps | any area saving | `progress` | `offlineMaps.region.saving` "Saving · 47%" |
| | else any area paused | none | `offlineMaps.region.paused` "Paused · 47%" |
| | else any area failed | none, error | `dashboard.status.notSaved` "Couldn't save all"; the page lists which parts |
| Ask | a question is running | `spinner` | `dashboard.status.thinking` "Thinking…" |
| | it answered while Ask was closed | `dot` | `dashboard.status.answerReady` "Answer ready" |
| | it failed while Ask was closed | none, error | `dashboard.status.notAnswered` "Couldn't answer" |
| Lookout | incoming invitations | `dot` | `dashboard.status.invitations` "2 invitations" |
| | else sharing your location | `live` | `dashboard.status.sharing` "Sharing with 2" |
| Timeline (apps) | recording on (recording, saved, saving battery) | `live` | `locationRecording.status.recording` "Recording" |
| | recording paused | none | `locationRecording.pausedIndefinitely` "Paused" |
| Collections, Routes, Canvases | a change of theirs couldn't sync | none, error | `offline.sync.failed` "Couldn't sync" |
| | changes of theirs are queued | none | `dashboard.status.pending` "2 to sync" |

**Percent.** The offline percent is each saving area's own percent (the store's existing count: the engine's on the apps, saved + failed over total on the web), averaged weighted by the area's part count, floored. Areas with no count yet are averaged plainly.

**Queue mapping.** A library tile owns the queue entries whose `type` starts with its prefix: `bookmark:` for Collections, `route:` for Routes, `canvas:` for Canvases. Layers queue no writes.

**What was left out, and why:**

- **Directions.** Guidance takes the whole screen and hides the dashboard, so the tile is never on screen while it runs.
- **Offline maps "Up to date".** Saved areas at rest show nothing. A tile that always has a second line stops being noticed when it matters.
- **Lookout sharing on the web.** The web keeps share state inside `FriendList.vue`, not in a store, and shares only while the page is open. The web's Lookout tile shows invitations only.
- **Timeline on the web.** Recording is native only (18d).
- **Imports.** No library import runs in the background on any client yet (28e is unbuilt).

## Ask keeps running

Before this, leaving Ask cancelled its question (19, *Leaving Ask*), so the dashboard could never show one. Now:

- **Leaving Ask** clears its places, reach and trip from the map as before, but a running question carries on. A finished conversation is reset as before.
- **Ask's store** knows whether Ask is open (`enter` and `leave`, called when Ask appears and when it leaves the stack). A question that finishes or fails while Ask is closed sets `unseen` to `done` or `error`; opening Ask clears it, as does `reset`.
- **The Ask tile** opens the conversation while its status shows: the web passes the current question (`/ask?q=…`), which Ask treats as the open one; the apps pass the thread id. Otherwise it opens Ask's home as before.
- **A trip** proposed while Ask is closed isn't planned, so it can't take over Directions. It's planned when the conversation opens again.
- **Stop**, a new question and opening another thread still cancel.

This also settles 19's open question 1 on the web: a cited place pushed over Ask no longer leaves the question stuck at running.

## Presentation

The status sits on the tile's second line, small and secondary (error colour for errors). Nothing goes beside the text, so the words never truncate in a two-column grid. The mark sits on the icon's top-trailing corner (spinner, pulse or dot) and progress is a thin bar along the tile's bottom edge. Screen readers read the tile as its title with the status as its value; the marks are hidden from them.

- **Web:** a `Spinner` in a card-coloured disc, a pinging `primary` dot (still with reduced motion) or a still dot, ringed in the card colour; a 4 px `primary` bar.
- **iOS:** a mini `ProgressView`, a `circle.fill` with the repeating pulse symbol effect, or a dot, in the tile's colour on a background-coloured ring; a system linear `ProgressView` tinted with the tile's colour. The button's `accessibilityLabel` is the title and its `accessibilityValue` the status.
- **Android:** a small `CircularProgressIndicator`, a pulsing dot (still with reduced motion) or a dot in `colorScheme.primary`, ringed in `surfaceContainerHigh`; M3 Expressive's `LinearWavyProgressIndicator` for progress; errors in `colorScheme.error`. The card merges its semantics with the title as `contentDescription` and the status as `stateDescription`.

**Copy fits the tile.** Shorter dashboard keys stand in where the page's own words would truncate: `dashboard.status.sharing` "Sharing with 3", `dashboard.status.pending` "2 to sync", `dashboard.status.notSaved` "Couldn't save all", `dashboard.status.notAnswered` "Couldn't answer".

## Acceptance checks

1. Saving two areas shows one bar and one weighted percent; pausing both shows "Paused · n%"; a failed area shows "Couldn't save all".
2. Asking, then closing Ask, shows "Thinking…"; when it answers, "Answer ready"; tapping the tile opens that conversation and clears it.
3. An incoming invitation shows on Lookout over sharing.
4. A canvas edited offline shows "1 to sync" on Canvases only.
5. VoiceOver and TalkBack read "Offline maps, Saving · 47%".

## Screenshots

`/tmp/parchment-native/tile-status/<client>-<light|dark>-<scenario>.png`, one shot per scenario with every tile in it, from `--tile-status-fixture busy|settled|failed` on the apps (debug only; it runs the real model):

- `busy`: saving 47%, Thinking…, sharing with 3 (web: 1 invitation), recording, 2 and 1 to sync
- `settled`: paused 47%, Answer ready, 2 invitations, recording paused
- `failed`: Couldn't save all, Couldn't answer, Couldn't sync on Canvases

The web has no fixture flag; its shots come from a throwaway page that mounts `DashboardTile` with the same scenarios.

## As built

- **Web:** `lib/dashboard/tile-status.ts` (11 tests), `useTileStatuses`, `DashboardTile.vue` (the six hand-copied tile cards are one component now), `lib/offline/region-percent.ts` shared with `RegionRow.vue`. The ask store gained `enter`, `leave` and `unseen` (3 tests).
- **iOS:** `lib/dashboard/TileStatus.swift` (`TileStatuses`), `components/dashboard/DashboardTileStatus.swift` (the store reader and `TileStatusIndicator`), `AskStore.enter/leave/unseen`, `AskService` plans trips only while Ask is open. `TileStatusTests`, `AskUnseenTests`.
- **Android:** `lib/dashboard/TileStatus.kt`, `components/dashboard/DashboardTileStatus.kt` (`rememberTileStatuses`, `TileStatusIndicator`), the same Ask store changes. `TileStatusTest`.

## Platform differences

- **Web:** no Timeline status (recording is native only) and no Lookout sharing status (see above).
