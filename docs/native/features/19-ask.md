# 19 · Ask

Ask answers questions about places and getting around ("quiet coffee shops to work from", "is the Q running?", "a 20 mile loop around the lake"). The server runs a language model over Parchment's own place, transit and routing data. It streams each search as it runs and finishes with a short answer, the places it cites (each with a reason and sometimes a review quote), the web pages it read, and follow-up questions. The cited places show on the map as search badges. An answer can also propose a trip to open in Directions, or save a route or canvas to the library.

Ask is reached from the dashboard's Ask tile, the search field (an **Ask** row, or Return on a question), "Ask about this place" in a place's More menu, and "Find on the web" under text search results. A user may use it on the server's key within their plan's monthly allowance, or on their own OpenRouter key on any plan.

02 hides the Ask tile, 10 defers "Ask about this place" and the "Not on the map yet" card, 12 skips the Ask suggestion and `intent: ask`, 13d shows Ask recents as plain text searches, and 11 leaves the Ask settings page empty. This feature fills in all of those.

## Phases

| Phase | What ships | Clones (beyond the shared core below) | Needs |
|---|---|---|---|
| **19** · Asking and answers | Access and the locked states; the dashboard tile; the search field's Ask row and Return on a question; the conversation (question, live trace, answer with place mentions, place cards with reasons and review quotes, sources, follow-ups, "More nearby", empty and error states); streaming on both platforms; cited places and the travel-time area on the map | `views/ask/Ask.vue` (minus history, subjects, skills, connect), `components/ask/AskExchange.vue` (minus trip, route and canvas), `AskTrace.vue`, `AskLoader.vue`, `AskAnswer.vue`, `AskInlineChip.vue`, `AskReviewQuotes.vue`, `AskSources.vue`, `AskFollowUps.vue`, `AskComposer.vue`, `composables/ask/useAskContext.ts`, `lib/ask/mentions.ts`, `sse-events.ts`, `ask-access.ts`, `ask-quota.ts`, `ask-skills.ts`, the Ask parts of `services/search/search-suggestions.service.ts`, `services/command/commands/search-commands.ts` and `lib/search/search-match.ts`, the Ask tile in `components/dashboard/DashboardHome.vue` | 10, 10b, 11b, 12 |
| **19b** · Asking about a place, and places found on the web | "Ask about this place" (10's More menu); the about-a-place composer; the `find-on-web` skill and the "Find on the web" row in text search results; draft places while a web lookup reads; opening a lone web-found place by itself; the "Not on the map yet" card in the place view | `Ask.vue` (`placeId`, `point`, `skill`, `firstAboutPlace`, the auto-open watcher), `components/place/FindOnWebRow.vue`, `components/place/details/UnmappedPlaceCard.vue`, `askAboutPlace` in `components/place/header/PlaceActions.vue` | 19 |
| **19c** · Trips, routes and canvases in answers | The proposed trip planned through Directions and drawn on the map, the trip card, "All ways to get there" and "Open trip"; the saved-route card; the saved-canvas row; keeping the library in step with `archived` events | `AskExchange.vue` (trip, route, canvas), `AskTripCard.vue`, `AskRouteCard.vue`, `composables/ask/useAskTripPreview.ts`, `lib/ask/ask-trip.ts`, `syncLibrary` in `services/ask/ask.service.ts` | 19; 14, 14b, 14c, 14d; 13e; 17b |
| **19d** · History and Settings → Ask | Saved conversations (end-to-end encrypted personal blob), the conversation list, reopening a conversation, Ask questions in Recents; the Settings → Ask page with this month's usage | `Ask.vue` (`thread`, `showHistory`), `components/ask/AskThreadList.vue`, `AskUsageSection.vue`, `services/ask/ask-history.service.ts`, `ask-settings.service.ts`, `lib/ask/ask-threads.ts`, `views/settings/pages/AskPage.vue`, `recordAskSearch` and `forgetAskSearches` in `stores/recents.store.ts`, the `kind: ask` branches of `search-suggestions.service.ts` and `services/place/place-display.ts` (`recentSearchRoute`) | 19; 11, 11b; 13, 13d |
| **19e** · Connect OpenRouter | The **Connect OpenRouter** button on the locked states and the OAuth PKCE round trip that saves the user's own key | `services/ask/openrouter-connect.service.ts`, `lib/ask/openrouter-pkce.ts`, `views/ask/ConnectOpenRouter.vue` | 19; 13h's link handling |

Ship them in order. 19b, 19d and 19e need only 19; 19c also waits on Directions. Each phase has its own acceptance checks and screenshots.

**Shared core** (19, used by every phase):

- types: `server/src/types/ask.types.ts` (`AskEvent`, `AskAccess`, `AskQuota`, `AskCitation`, `AskSource`, `AskPoint`, `AskEndpoint`, `AskStop`, `AskTripTime`, `AskWhere`, `AskTurn`, `ASK_SKILLS`) and `ask-preferences.types.ts` (`AskPreferences`, `ASK_HISTORY_DAYS`, `DEFAULT_ASK_PREFERENCES`), re-exported by `web/src/types/ask.types.ts` with the web's own `AskStep`, `AskTrip`, `AskTripPlan`, `AskExchange` and `AskThread`
- `stores/ask.store.ts`: `access`, `exchanges`, `threadId`, `threadCreatedAt`, `threads`, `current`, `isRunning`, `history`, and the `start` / `apply` / `fail` / `setPlan` / `restore` / `reset` reducer. Port it with `ask.store.test.ts`
- `services/ask/ask.service.ts`: `loadAccess`, `ask`, `cancel`
- `stores/preferences/ask-preferences.store.ts` (from 11b's `ask` section)

## Scope

**Deferred:**

| What | Waits for | Why |
|---|---|---|
| **Ask about this spot** (`ContextMenu.vue` → `askAboutPoint`, `/ask?lat&lng&name`) | Map context menu | The long-press menu is its own feature (10, 14 and 17 defer it too). 19b handles the `point` route params already, so the menu only has to push the route. |
| The **upgrade banner** on the locked states (`UpgradeBanner.vue`) | Billing | Store purchase rules differ per platform (11). Until then the locked states show their own text and buttons only. |
| **Paste a key** (`ask.locked.addKey`) and Settings → Ask → **Manage** (`settings.ask.key.action`) | Integrations | Both open Settings → Integrations, whose OpenRouter form (key and model) belongs to that feature. Until then both open the Integrations route as it stands. |
| **AI assistants** (Settings → Connections, `AssistantConnector.vue`, the `/mcp` connector) | Connections | 11 gives the Connections page to a later settings phase. Ask's `enabled` setting already gates `/mcp` on the server. |
| **Add to map** and **Tell mappers** on the "Not on the map yet" card | OSM editing | They open `quickEditNew`, `quickEditElement` and `noteCreate`, which are placeholders in both apps. 19b ships the card's text and shows the buttons once those views exist. The "leaves mappers a note" line needs the OpenStreetMap account from Integrations. |
| Hover highlighting between cards and badges (`place-hover`, `setHoveredPlace`), Tab to Ask, the palette's Ask command (`CommandName.ASK`) | Not planned | Desktop-only, as in 10 and 12 |
| Voice input | Not planned | The web has none. Both system keyboards already offer dictation in the composer. |

## What the apps have today

| | iOS | Android |
|---|---|---|
| Ask route | `AppRoute.ask(AskQuery)` with `question`, `skill`, `placeId`, `placeName`, `lat`, `lng`, `thread`, parsed in `lib/router/RouteParser.swift` from `q`, `skill`, `place`, `name`, `lat`, `lng`, `thread` | `Route.Ask` with the same, in `lib/router/RoutePath.kt` |
| Views | 19 built: `views/ask/AskView.swift` (see *iOS build notes*); `ConnectOpenRouterView.swift` a placeholder | 19–19e built: `views/ask/Ask.kt`, `ConnectOpenRouter.kt` (see *Android build notes*) |
| Dashboard tile | `components/dashboard/DashboardHome.swift` leaves Ask out ("Ask joins these once its feature can check the user's access") | `DashboardHome.kt` shows `askTile` from `rememberAskOffered()` |
| Settings | `AppRoute.askSettings`, an empty page | the same |
| HTTP | `lib/api/ApiClient.swift`: `URLSession`, bearer token per server, 15 s request timeout, no streaming | `lib/api/ApiClient.kt`: OkHttp 5, bearer token, a call timeout, `webSocketClient()` for realtime; no SSE |
| From 10, 10b, 12 | place seeding, `getPlaceRoute`, fit-bounds, the `PlaceCard` row, the search results layer and its badge tap, the search field and suggestions | the same |
| From 11b | the `ask` preferences section is fetched, saved and pushed as `preferences:updated` | the same |

**New in both apps:** the Ask types, store, service and stream client; the conversation view and its components; the reach layer; the ports listed per phase.

### iOS build notes (19)

- **Files:** `types/Ask.swift`; `lib/ask/SseParser.swift`, `AskText.swift` (mentions, `isAskOffered`, `formatResetDay`, `turnQuestion`, tool symbols); `stores/ask/AskReducer.swift`, `AskStore.swift`; `services/ask/AskService.swift` (with `AskContext`); `ApiClient.stream`; `components/ask/` (`AskExchangeView`, `AskTrace`, `AskAnswerText`, `AskPlaceCards`, `AskComposer`); `components/map/AskReachLayers.swift` through `AreaOverlays` (shared with 21b's `AreaLayers`).
- **Cited places** draw through `SearchStore` with Ask's route as its owner; a view pushed over Ask covers them, and leaving Ask clears them and the conversation.
- **The reveal** fades words, 14 ms apart and 250 ms each: each word (`AskText.revealWords`, with its trailing space; a mention counts as one) is its own `Text` tagged with a `TextAttribute` carrying its index, which the `TextRenderer` reads from each run.
- **Sheet height:** `SheetStore.requestContentDetent` asks the content sheet for one of the open route's heights; Ask asks for full when a composer takes focus and for half when a question is sent.

### iOS build notes (19b)

- **Find on the web:** `components/place/FindOnWebRow.swift`, in `SearchView` under the empty state or after the last page of results, for a finished online text search while Ask is offered (not for results shown from saved areas).
- **A lone web-found place** opens when the stream ends with exactly one citation and a finished `find_place_on_web` step (`AskText.loneWebPlace`), only while Ask is on screen.
- **Not on the map yet:** `components/place/details/UnmappedPlaceCard.swift` at the top of the overview, title and description only; Add to map, Update map and Tell mappers wait for OSM editing (*Scope*).
- **Checked** against a stand-in server (session, access, an empty `/search` and an SSE stream with a step, a draft filling in and one cited web place): the row under empty results, the draft while reading, and the place opening by itself with its card. No live model.

### iOS build notes (19c)

- **Files:** `lib/ask/AskTrips.swift` (`endpointPlace`, the 50 m current-location rule, the stops with their stays and arrive-by, `proposedTrip`); `components/ask/AskTripCard.swift` (the trip card, `AskRouteCard`, `AskCanvasRow`); `components/directions/TripOpener.swift` (`useOpenTrip`, shared with Directions); `DirectionsStore.preview` and `showPlan`.
- **Planning:** `AskService` plans a `trip` event as it arrives: Directions' stops, time and mode are set, the answer's `plan` is shown through `TripResponse.tripsResponse` without a request (else Directions plans), and only the chosen trip is drawn (`selectTrip`). Leaving Ask clears the trip unless Directions or a trip page is next.
- **Checked** against a stand-in stream whose `plan` came from the offline planner (21d) over stand-in packages: the card with the trip row, All ways and Open trip, and the trip on the map. The saved-route card and `archived` weren't run live.

### iOS build notes (19d)

- **Files:** `lib/ask/AskThreads.swift` (`savedThread`, `isThreadExpired`, `threadGroups`, and a saved exchange back as an `AskExchange`); `stores/ask/AskHistoryStore.swift` (the `ask-threads` blob through `IdentityStore`, the recents list's merge and cap); `components/ask/AskThreadList.swift`; `stores/preferences/AskPreferencesStore.swift` (the `ask` section, adopted with the rest of 11b's preferences and saved optimistically with `PUT { ask }`); `views/settings/pages/AskPage.swift`.
- **Threads are kept as the web's JSON** (`AskThread.row`), so both read and write the same blob. A list not yet merged with the account's isn't saved, as with recents.
- **Recents:** the first question of a saved thread is an `ask` recent; tapping it opens `/ask?q=…&thread=…`, which restores the thread and plans its trip again.
- **Fixed:** `AskStore.preference` read `ask` from the synced sections, which never held it, so every Ask setting read as its default.
- **Checked** on a stand-in server: Settings → Ask with the system key's usage. Saved threads weren't run live (a stand-in account has no identity to open the blob); the thread logic is unit-tested.

### iOS build notes (19e)

- `lib/ask/OpenRouterPkce.swift` (verifier, state, S256 challenge, the authorize URL, the callback's code checked against the state), `services/ask/OpenRouterConnectService.swift` (the key exchange with OpenRouter, then `POST /integrations`, then access loaded fresh) and `views/ask/ConnectOpenRouterView.swift`, which runs SwiftUI's `webAuthenticationSession` with `callback: .https(host:path:)` and the shared browser session. The pending verifier lives only in the view's task: the session returns the callback in-process, so nothing has to survive a relaunch.
- Connect shows only on the hosted server (`ServerPreset.production`); success and cancel go back to the question, failure shows `ask.connect.failed` with Paste a key.
- **Not run live:** completing it needs a real OpenRouter sign-in and the hosted API (down during this run); the PKCE vector, the URL, the state check and the hosted-only rule are unit-tested.

### Android build notes (19–19e)

- **Files:** `types/AskTypes.kt`; `lib/ask/` (`SseParser.kt` with `decodeAskEvent`, `AskText.kt`, `AskReducer.kt`, `AskThreads.kt`, `AskTrips.kt`, `AskContext.kt`, `AskFrame.kt`, `OpenRouterPkce.kt`), each with a JVM test under `test/.../lib/ask/`; `stores/ask/AskStore.kt`, `AskHistoryStore.kt`; `stores/preferences/AskPreferencesStore.kt`; `services/ask/AskStream.kt`, `AskService.kt`, `OpenRouterConnectService.kt`; `components/ask/` (`AskExchange`, `AskTrace`, `AskAnswerText`, `AskPlaceCards`, `AskComposer`, `AskTripCard`, `AskThreadList`); `components/map/AskReachLayer.kt`; `components/place/FindOnWebRow.kt`, `components/place/details/UnmappedPlaceCard.kt` with `lib/place/UnmappedPlace.kt`; `views/settings/pages/AskPage.kt`.
- **Streaming without `okhttp-sse`:** `ApiClient.stream` posts with no call timeout and a 120 s read timeout, and `AskStream` cuts the body with the ported `SseParser`, so the parser the tests cover is the one that ships. Cancelling closes the connection under the blocking read.
- **Questions run in the app scope** (`AskService`), so rotation, the sheet and views pushed over Ask never cancel one; leaving Ask (no `/ask` left in the back stack) cancels it, clears the places, the reach and, unless Directions or a trip page is next, the trip.
- **Cited places** draw through `MapCanvasState.searchResults`, as Search's do; the reach is a view-owned effect like the offline areas, in the `route` slot.
- **Sheet:** `LocalSheetRaise` (beside 14's `LocalSheetLower`) raises the sheet when a composer takes focus; sending lowers it to half. The composer rides `LocalSheetHiddenBottom` like 21b's footer, over a strip of the sheet's colour.
- **The reveal** rebuilds the answer's `AnnotatedString` per frame with each word's alpha; the pin is inline content, so nothing reflows. Off with animations off.
- **19c:** `DirectionsStore.preview` sets the stops, time and mode and shows the answer's `plan` through `tripsResponse` without a request, else plans; `AskService` picks the trip (`tripIndex` or `proposedTrip`) and selects it. Routes and canvases follow `archived` through `followArchived`.
- **19d:** the `ask-threads` blob reuses 13d's `RecentsList` over the account's blob backend (`AccountBlobBackend`, shared with recents). Ask recents open `/ask?q&thread`. `AppPreferences` hands the account's `ask` section to `AskPreferencesStore`, which saves optimistically with `PUT { ask }` and shows `settings.ask.saveFailed` in a snackbar when refused.
- **19e:** Connect opens OpenRouter in a Custom Tab with the verifier, state and return route in `SharedPreferences`; `https://map.parchment.app/connect/openrouter` joins 13h's verified App Link filter and arrives as `Route.ConnectOpenRouter(code, state)`. Shown only on the hosted server.
- **Checked** on a stand-in: `--es ask-fixture answer|reach|web|stall|error|quota|locked|off|unconfigured|own` (`views/debug/AskFixture.kt`, places from `src/debug/assets/ask-fixture.json`, three Charlotte cafés from production search) behind a throwaway local proxy faking the session. Not run live: a real model, 19c's trip card (the fixture sends no trip), review quotes (the cited places have no reviews), and the OpenRouter round trip (no hosted session; the PKCE vector, URL and state check are unit-tested).

---

# Phase 19 · Asking and answers

## Access (`GET /ask/access`, `isAskOffered`)

- **Request:** `GET /ask/access` (signed in). The response is an `AskAccess`:
  - `{ allowed: true, keySource: 'own' }`: the user's own OpenRouter key.
  - `{ allowed: true, keySource: 'system', quota }`: the server's key; `quota` is `{ used, limit, remaining, resetsAt }`, or `null` with no monthly limit.
  - `{ allowed: false, reason }` with `not-configured` (no key anywhere), `not-permitted` (system key only, and the user holds none of `ask:trial`, `ask:basic`, `premium:ask`), `turned-off` (the user's own setting), or `quota-exceeded` with `limit` and `resetsAt`.
- **Allowances:** `premium:ask` 1,000 questions a UTC month, `ask:basic` 50, `ask:trial` 5, the best one held winning; a server can override each (`ASK_QUESTIONS_*`), where 0 means no limit. The apps never compute this; they read `quota`.
- **Offered** (`isAskOffered`, port with its test): `allowed`, or `reason` is `not-permitted` or `quota-exceeded`. Offered means the entry points show; a user who can't ask yet gets the locked state with a way in. `not-configured` and `turned-off` hide every entry point.
- **When it loads:** once a session, quietly (no error toast), when the dashboard or a place panel first shows. Again, fresh, when Ask opens and the cached access isn't `allowed`; after the `enabled` setting changes (19d); after sign-in or switching account; and after connecting OpenRouter (19e). A `429` from `POST /ask` replaces it (*Streaming*).
- Signed out, Ask isn't offered and nothing is requested.

## Entry points

1. **Dashboard tile** (02): the Ask tile (`ask.title`, `MessageCircleQuestion`, teal) between Directions and Lookout, only while offered. Opens `/ask`.
2. **Search suggestions** (12's typed-query list), only while offered. One extra row:
   - **Title:** the query as typed. **Icon:** `ItemIcon` `sm` solid circle, `MessageCircleQuestion`, the `default` category colour. **Heading:** `palette.commands.search.groups.ask` ("Ask").
   - **Where:** at the top of the list (group `ask`, before 12b's `browse`, Recents, Brands, Categories, Places) when the autocomplete response's `intent.intent` is `ask` and the `suggest` setting is on; otherwise at the bottom (group `askLast`, same heading). Port the order from `SEARCH_GROUP_ORDER`: `browse`, `ask`, `frequents`, `suggestedCategories`, `recents`, `brands`, `categories`, `places`, `askLast`.
   - When the suggestions request fails, the Ask row still shows, at the bottom.
   - **Tap:** ends search and opens `/ask?q=<query>`.
3. **Return on a question** (12's `performSearch` match): a committed text search whose response has `intent.intent === 'ask'`, while `suggest` is on and Ask is offered, opens `/ask?q=<query>` in place of the results (`searchMatchRoute` with `offerAsk`), pushed over `/search` like any match, so back lists the results. Remove 12's "`intent: ask` is skipped".
4. 19b adds the place's More menu and the Find on the web row; 19d adds Recents and Settings → Ask → See all.

## The Ask page (`Ask.vue`)

`/ask` in the content sheet. What it shows, in this precedence:

| State | When | Shows |
|---|---|---|
| Loading access | Access isn't known yet | A centred spinner |
| Not set up | `not-configured` | Empty state, `MessageCircleQuestion`, `ask.notConfigured` |
| Turned off | `turned-off` | Empty state, `PowerOff`, `ask.off.title`, an outlined `ask.off.action` button → Settings → Ask |
| Quota used | `quota-exceeded` | Inline empty state, `MessageCircleQuestion`, `ask.quota.title`, `ask.quota.description` with the reset day (`formatResetDay(resetsAt, locale)`: month and day, in UTC). Then 19e's Connect button and the Paste a key button |
| Not permitted | `not-permitted` | `ask.locked.description`, then the same two buttons |
| Conversation | A question in the route (`q`), or exchanges in the store | The exchanges, then the follow-up composer |
| Home | No question (19d adds the conversation list here) | The composer, `ask.placeholder` |

- **Starting:** with `q` in the route, when access is `allowed` and the question isn't already the current one (same text and skill), ask it as a new conversation. Changing `q` while the page is open starts another.
- **Home composer:** submitting pushes `/ask?q=<text>` (trimmed; empty does nothing), so back returns to Home.
- **Follow-up composer:** placeholder `ask.followUp`, pinned to the bottom of the sheet. Disabled while a question runs. Submitting asks it as a follow-up in the same conversation.
- **Tapping a follow-up question** asks it as a follow-up, unless one is running.
- **Leaving Ask** (closing the page, going back past it, opening another top-level view): clear the cited places and the reach from the map. Since [30](30-tile-status.md), a question in flight keeps running and the dashboard's Ask tile reports it; it used to be cancelled here. **Pushing a view over Ask** (a place, a search, a trip) doesn't cancel. The question keeps running and its answer is there on return. See *Open questions* 1.

## A question (`ask`, `askStore.start`)

1. Cancel any question in flight.
2. **History:** for a follow-up, `askStore.history`: every finished exchange as a `user` turn (`turnQuestion`: the question, or `Find "<subject>" on the web` for the skill) and an `assistant` turn (the answer text, then one line per cited place, `<name> (<id>)`). For a new conversation, none. Send at most the **last 12 turns** (the server's `maxItems`); see *Open questions* 2.
3. **Start the exchange:** `{ question, skill?, steps: [], text: '', places: [], startedAt: now, status: 'running' }`. A new conversation replaces the exchanges and gets a new `threadId` (UUID) and `threadCreatedAt`; a follow-up appends.
4. **Context** (`useAskContext`), read fresh for each question:
   - `lat`, `lng`: the map camera's centre.
   - `here`: the device's last fix, only when `shareLocation` is on and a fix exists. Asking never prompts for location permission.
   - `places`: only when `shareLocation` is on, the user's Home, Work and other frequents (`frequentType` bookmarks) as `{ name, lat, lng }`, with Home and Work named by their label keys. At most 10. Empty until Library (13c) has bookmarks.
   - `units`: the app's unit system.
   - `vehicles`, `routingPreferences`, `excludedModes`: from Directions (14d). Leave them out until it ships.
5. **Send** `POST /ask` (*Streaming*) and apply each event.
6. **After the stream ends:** apply `done`. 19d saves the conversation.

## Streaming (`POST /ask`)

### Request

`POST <server>/ask` with:

- `Authorization: Bearer <session>` (as every API call), `Content-Type: application/json`, `Accept: text/event-stream`, `Accept-Language: <app language>` (00b).
- **Body:** `{ question, history?, skill?, placeId?, point?, lat?, lng?, here?, places?, units?, vehicles?, routingPreferences?, excludedModes? }`.
- **Limits** (the server returns 422 past them): `question` 1–500 characters, `history` at most 12 turns of at most 4,000 characters each, `places` at most 10 with names up to 60 characters, `vehicles` at most 20. The composers cap input at 500 characters (*Open questions* 3).

### Failure before the stream

A non-2xx response carries JSON `{ message, reason?, limit?, resetsAt? }`, localised by `Accept-Language`:

| Status | `reason` | Do |
|---|---|---|
| 429 | `quota-exceeded` | Replace the cached access with `{ allowed: false, reason, limit, resetsAt }` (the page switches to Quota used) and fail the exchange with `message` |
| 403 | `not-permitted`, `turned-off` | Fail the exchange with `message`; reload access fresh |
| 501 | `not-configured` | Same |
| 401 | | The client's session-expired handling (01) |
| other (422, 5xx, no connection) | | Fail the exchange with `message`, else `ask.error` |

### The stream

`Content-Type: text/event-stream`. Each frame is `event: <type>\ndata: <JSON>\n\n`. The JSON's own `type` field is authoritative; `event:` repeats it. There are no `id:` lines, no `retry:` and no comment heartbeats.

- **Parse** as `createSseParser` does (port with `sse-events.test.ts`): buffer the bytes, split on a blank line, join each frame's `data:` lines (prefix and one leading space removed) with `\n`, decode. A frame split across reads carries over. Decode as a tagged union on `type`; skip a frame with an unknown `type` or JSON that won't decode, rather than failing the question.
- **Gaps:** the server writes nothing while the model thinks. One model call may take up to 60 s (the OpenRouter timeout) and a question up to 10 model calls. So: **no total timeout**, and an idle read timeout of **120 s**. The apps' 15 s default doesn't apply to this request.
- **End:** the stream closes after `done`. A stream that closes without `done` is treated as done. A broken connection mid-stream fails the exchange with `ask.error`, keeping steps already shown.
- **Cancel:** cancelling the task closes the connection. The server sees the abort and stops emitting. A cancelled exchange is neither failed nor finished; see *Stop* under *Native design*.
- **Never retried automatically.** Each question counts against the month's allowance, even when it fails (*Open questions* 4).

### Events (`askStore.apply`)

| Event | Payload | Effect on the current exchange |
|---|---|---|
| `step` | `id`, `tool`, `label`, `detail?`, `status` (`running` → `done` or `failed`), `found?` | Add the step, or replace the one with the same `id` |
| `draft` | `id`, `place` (a `PlaceDraft`, `geometry` optional) or `null` (19b) | Set or remove `drafts[id]` |
| `reach` | `geometry` (`Polygon` or `MultiPolygon`) | Set `reach` |
| `trip` | `from`, `to`, `kind`, `stops?`, `time?`, `lines?`, `plan?`, `tripIndex?` (19c) | Set `trip` |
| `answer` | `text`, `places` (`AskCitation[]`: `place`, `reason`, `reviews?`), `browse?`, `followUps?` (≤ 3), `sources?` | Set them all; clear `drafts` |
| `route` | `id`, `name`, `mode`, `distance`, `duration`, `elevationGain?` (19c) | Set `route` to `{ id, name }` |
| `canvas` | `id`, `name` (19c) | Set `canvas` |
| `archived` | `kind` (`route` or `canvas`), `id`, `archived` (19c) | Not stored on the exchange; updates the library entity's `archivedAt` |
| `error` | `message` | Fail: `status: 'error'`, `error: message`, clear drafts, set `finishedAt` |
| `done` | | If still running: `status: 'done'`, clear drafts, set `finishedAt` |

Every cited place came from a search: the server drops ids the model invented. The apps trust the payload.

### iOS

- Add `ApiClient.stream(_ path: String, body: some Encodable) -> AsyncThrowingStream<Data, Error>` beside `send`. It builds the request the same way (base URL, per-server token, `Accept-Language`), runs it on its own `URLSession` with `timeoutIntervalForRequest = 120` and `timeoutIntervalForResource` at its maximum, and calls `URLSession.bytes(for:)`. A non-2xx status reads the whole body and throws `ApiError` with the decoded `{ message, reason, limit, resetsAt }`.
- **Frames:** iterate `AsyncBytes`, append to a `[UInt8]` buffer, and cut frames at `0x0A 0x0A`. Decode each frame as UTF-8 only once it's whole, so a multi-byte character split across reads survives. Don't use `bytes.lines`: `AsyncLineSequence` drops empty lines, which are the frame boundaries.
- `AskService.ask` runs the stream in a `Task` it keeps, applying events to the `@Observable` `AskStore` on the main actor. `cancel()` cancels the task, which cancels the data task.
- **Backgrounding:** wrap the question in `UIApplication.beginBackgroundTask` (ended on finish or cancel), so a quick app switch doesn't kill it. If the system suspends the app anyway, the read fails and the exchange shows the error with Try again.

### Android

- Add `com.squareup.okhttp3:okhttp-sse` (the same `okhttp` version ref) and use `EventSources.createFactory(client).newEventSource(request, listener)` with a `POST` request and JSON body. The client is `ApiClient.http.newBuilder().readTimeout(120, SECONDS).callTimeout(0, MILLISECONDS)`, keeping the auth and `Accept-Language` interceptors.
- `AskStream.events(body): Flow<AskEvent>` is a `callbackFlow`: `onEvent(id, type, data)` decodes `data` with kotlinx.serialization (`ignoreUnknownKeys`, a `type`-discriminated sealed class, unknown types dropped); `onClosed` closes the flow; `onFailure(t, response)` reads a non-2xx `response` body as the error JSON, otherwise throws `t`. `awaitClose { eventSource.cancel() }`.
- The question runs in the Ask store's application-scoped `CoroutineScope`, not a composable's, so rotation, the sheet moving and views pushed over Ask don't cancel it. `cancel()` cancels that job.

## The conversation (`AskExchange.vue`)

Each exchange, in order, top to bottom:

1. **Question:** the question text. In 19b, a skill shows its label above it (`ask.skills.findOnWeb` with a globe).
2. **Trace** (`AskTrace.vue`):
   - **While running:** the loader: the label of the most recent running step, else `ask.starting` ("Reading your question"), and the seconds since `startedAt` to one decimal ("3.4s"), ticking every 100 ms. The steps list below it is open.
   - **Finished with steps:** a collapsed toggle, `ask.trace.searchedFor` with the seconds rounded (at least 1) between `startedAt` and `finishedAt`. Tapping it opens the list.
   - **Step row:** a spinner while running, a red × when failed, otherwise the tool's icon (*Tool icons*); then the `label` (as the server sends it), the `detail` in a monospaced capsule clamped to 3 lines, and `ask.trace.found` with `found` (`"{count} found"`) when present.
3. **Error** (`status: 'error'`): error empty state, `ask.error`, the message as its description, and an outlined small **Try again** (`ask.retry`) that asks the current exchange's question again with its skill (a follow-up when there's more than one exchange; in 19b, with its place or point too).
4. **Answer text** (`AskAnswer.vue`), when non-empty:
   - **Mentions** (`splitMentions`, port with its test): the first occurrence of each cited place's name (or `placeType` when unnamed; names of 2 characters or less are skipped; longer names match first) becomes a tappable mention with a map-pin glyph that opens that place.
   - **Reveal:** an answer that arrives while the user watches fades in word by word, 14 ms apart, each word over 250 ms. An answer reopened, restored or scrolled back to shows at once. Respect Reduce Motion.
   - Plain text: the server asks for at most two short sentences and never asks for Markdown (*Open questions* 5).
5. **Nothing found:** finished with no text, places, trip, route or canvas: inline empty state, `MapPinOff`, `ask.empty.title`, `ask.empty.description`.
6. **Places:** each citation, in order, as one card:
   - 10b's `PlaceCard` row (`plain`, `sm`, `rich`): icon, name, category, distance, open status, rating. Tapping seeds the place view with the citation's place and opens it (`setPartialPlace`, `getPlaceRoute`).
   - The `reason` in body text below it.
   - Up to two **review quotes** (`AskReviewQuotes.vue`): the review text in quotes, clamped to 2 lines, with a leading rule; under it the author, the source's name (from `place.sources` by `sourceId`, else the id) and how long ago (relative time), joined with " · ". A quote with a safe `http(s)` `url` opens it in the in-app browser.
7. **More nearby** (`ask.seeAll`, "More nearby: {name}" with a trailing arrow): when finished and `browse.category` is set. Opens category results (`createSearchResultsRoute`) with `browse.category.id`, its `name` and, with 12b, `intentFilters(browse)`.
8. **Sources** (`AskSources.vue`): `ask.sources`, then one capsule per source with a globe and the site's name (`siteName(url)`: the host without `www.`), opening the URL in the in-app browser. Only `http(s)` URLs are tappable.
9. **Follow-ups** (`AskFollowUps.vue`): only on the latest exchange, once finished, when there are any. `ask.followUps`, then each question as a row with a corner-down-right glyph.

- **Earlier exchanges** sit above the latest at 60 % opacity, still fully interactive.
- **Scrolling:** a new question scrolls to its exchange, top-aligned. While it runs, the view follows the trace and answer as they grow unless the user scrolls away; it doesn't jump back.
- **Accessibility:** the loader's label is a polite live region, so VoiceOver and TalkBack announce each new step. Mentions are buttons, labelled with the place's name.

### Tool icons (`TOOL_ICONS`)

Lucide names, mapped per platform with 09a's icon set: `find_places` Search, `find_categories` Tag, `browse_category` LayoutList, `get_place` Info, `locate` MapPin, `places_within_reach` Timer, `search_along_route` Route, `plan_trip` Navigation, `travel_times` Clock, `transit_trips` and `transit_departures` TrainFront, `weather` CloudSun, `bikeshare_nearby` Bike, `saved_places` and `collection_places` Bookmark, `my_vehicles` Car, `web_search` and `find_place_on_web` Globe; anything else Search. (The server also has `archive`, `create_canvas`, `create_route`, `edit_route`, `get_canvas`, `my_canvases`, `my_collections`, `my_routes`, `save_place`, `share_canvas`, `transit_line`, `what_is_here` and `wildfires`. The web shows Search for those; so do the apps. See *Open questions* 6.)

## On the map

### Cited places

- The latest exchange's places draw through 12's search results layer (badges with names, the basemap POIs standing down), exactly as search results do: the web calls `searchStore.setSearchResults(places)`. Before the answer arrives, 19b's drafts that already have a geometry show the same way.
- **Framing:** whenever that list changes, fit the box of the places' centres and the reach polygon's outer-ring vertices (`boundsOfPoints`), max zoom **16**, with 10's padding. Nothing to fit, no move.
- **Tapping a badge** seeds and opens the place, as a card does.
- Only one owner draws into the results layer at a time. Opening search results from Ask (More nearby) replaces Ask's places, and coming back restores them.

### Travel-time area (`reach`)

A question like "coffee within a 10 minute walk" carries the searched area:

- **Source and layers:** `ask-reach`; a fill `ask-reach-fill-layer` and a line `ask-reach-line-layer`, below the search results layer and the selected-place pin.
- **Paint:** fill in the theme's accent (09b; on Android `colorScheme.primary`) at opacity 0.12; line in the same colour, 1.5 pt wide, opacity 0.65, round joins and caps.
- Shown while the latest exchange has a `reach`; replaced by the next one; re-added after style reloads.

### While another view covers Ask

As 12: a view pushed over Ask hides the results layer and the reach, and coming back restores them without a request. Closing Ask clears both and restores the POIs.

## Native design

Clone the content and behaviour above, not the web's page look. The web lays a conversation out as a document (bold question, plain answer). Both apps present it the way the platform's own chat surfaces do: the user's turns as their own bubbles and the assistant's as full-width rich content. Everything lives in the content sheet over the map, as on the web.

### Sheet

- `/ask` opens the content sheet at **half**. Focusing a composer raises it to **full**. Sending a question drops the keyboard and returns it to half, so the map can show the places the answer finds.
- **Entry and exit (00c):** Ask pushes onto the sheet's stack (iOS system push; Android shared axis X). Home → conversation is a push, so back returns to Home. Opening a cited place uses 00c's row-to-place transition from its card.

### iOS (Messages and Apple Intelligence)

- **Title:** `ask.title` as the inline navigation title, with the sheet's close button (`Button(role: .close)`).
- **Question:** a trailing bubble, as Messages draws your own message: `.body` text, accent-tinted capsule (`RoundedRectangle(cornerRadius: 18, style: .continuous)`, `Color.accentColor` fill, white text), max width 80 %. The skill label (19b) sits above it in `.footnote` secondary.
- **Answer area:** leading, full width, no bubble, as Apple Intelligence and Siri show rich answers.
  - **Loader:** `Image(systemName: "sparkle")` with `.symbolEffect(.variableColor.iterative)` (respecting Reduce Motion), the step label in `.subheadline` secondary, and the seconds in `.caption.monospacedDigit()` via a `TimelineView(.periodic(from:by: 0.1))`.
  - **Trace toggle:** the existing `components/ui/DisclosureReveal.swift` pattern: `.subheadline` secondary label with a `chevron.down` that rotates. Steps are a leading-ruled `VStack` in `.footnote`, the detail in `.caption.monospaced()` on `.fill.tertiary`.
  - **Answer text:** `.body`. Mentions are runs of an `AttributedString` with a `link` (`parchment-ask-place://<index>`), `.semibold`, the accent colour, and an inline `mappin` symbol (`Text(Image(systemName:))` concatenation), handled by `.environment(\.openURL, OpenURLAction { … })`. The word-by-word reveal is a `TextRenderer` (iOS 18) fading each run with its delay.
  - **Places:** an inset card (`.background(.background.secondary, in: .rect(cornerRadius: 16, style: .continuous))`) holding the place rows separated by inset dividers. Each row is 10b's place row; the reason is `.subheadline` under it; quotes are `.subheadline` secondary with a 2 pt leading rule and a `.caption` attribution. Pressed rows use `components/ui/PressedRowStyle.swift`.
  - **More nearby:** a `.borderless` button with a trailing `arrow.right`, `.subheadline`.
  - **Sources:** a horizontal `ScrollView` of `.bordered` `.small` capsule buttons with `globe` and the site name, opening `SFSafariViewController`.
  - **Follow-ups:** a `.footnote` secondary heading, then plain rows (44 pt) with `arrow.turn.down.right` and the question in `.subheadline`, inset separators.
  - **Empty and error:** `ContentUnavailableView` (`mappin.slash`; `exclamationmark.triangle` with a `.bordered` Try again), compact.
- **Composer:** pinned with `.safeAreaInset(edge: .bottom)`, a Liquid Glass capsule (`.glassEffect(.regular, in: .capsule)`) holding a `TextField(axis: .vertical)` with `.lineLimit(1...5)`, `.submitLabel(.send)` and the placeholder; then a 30 pt `arrow.up.circle.fill` send button in the accent colour, disabled (secondary) while the text is empty, as Messages does. While a question runs, the send button becomes `stop.circle.fill` (*Stop*).
- **Home** (19d fills the list): the composer at the bottom, unfocused on open (*Platform differences*).
- **Locked states:** `ContentUnavailableView` with the copy above; buttons are `.borderedProminent` (Connect, 19e) and `.bordered` (Paste a key), stacked.
- HIG: [Generative AI](https://developer.apple.com/design/human-interface-guidelines/generative-ai), [Text fields](https://developer.apple.com/design/human-interface-guidelines/text-fields), [Progress indicators](https://developer.apple.com/design/human-interface-guidelines/progress-indicators), [Sheets](https://developer.apple.com/design/human-interface-guidelines/sheets), [Materials](https://developer.apple.com/design/human-interface-guidelines/materials).

### Android (Material 3 Expressive)

- **Header:** 10's sheet header: `ask.title` in `titleLarge` with the close `IconButton` at the end.
- **Question:** a trailing bubble, as Google Messages draws your own message: `Surface(color = primaryContainer, shape = RoundedCornerShape(20.dp))`, `bodyLarge` in `onPrimaryContainer`, max width 80 %.
- **Answer area:** leading, full width, no bubble.
  - **Loader:** M3 Expressive `LoadingIndicator` (24 dp), the step label in `bodyMedium` `onSurfaceVariant`, and the seconds in `labelSmall` with tabular figures.
  - **Trace toggle:** a `TextButton` with the label and a chevron rotating via `animateFloatAsState`; the steps in `AnimatedVisibility` (expand and fade), a leading `VerticalDivider`, `bodySmall`, the detail in `labelSmall` monospace on `surfaceContainerHighest`.
  - **Answer text:** `bodyLarge` as an `AnnotatedString`. Mentions are `LinkAnnotation.Clickable` spans in `primary` with medium weight and an inline `location_on` (`InlineTextContent`). The reveal animates a word count; unrevealed words are drawn with zero alpha, so the layout never shifts.
  - **Places:** a `Surface(color = surfaceContainerLow, shape = MaterialTheme.shapes.large)` with the place rows separated by `HorizontalDivider`s (12's result-row style); reason in `bodyMedium`, quotes in `bodyMedium` `onSurfaceVariant` with a 2 dp leading bar and a `labelSmall` attribution.
  - **More nearby:** a `TextButton` with a trailing `arrow_forward`.
  - **Sources:** `AssistChip`s with a leading `public` icon in a `FlowRow`, opening a Custom Tab.
  - **Follow-ups:** `SuggestionChip`s, one per line, labels up to 2 lines. M3 gives suggestion chips to "dynamically generated suggestions, such as suggested responses".
  - **Empty and error:** icon, title, description and an `OutlinedButton`, centred, as in 10.
- **Composer:** pinned above the IME (`imePadding()`): a `Surface(color = surfaceContainerHigh, shape = CircleShape)` holding a `BasicTextField` (1–5 lines, IME action Send, the placeholder in `onSurfaceVariant`), then a `FilledIconButton` with `arrow_upward`, disabled while empty. While running it becomes `stop` (*Stop*).
- **Locked states:** centred icon, title and description, then a `Button` (Connect, 19e) and an `OutlinedButton` (Paste a key).
- M3: [Chips](https://m3.material.io/components/chips/guidelines), [Loading indicator](https://m3.material.io/components/loading-indicator/overview), [Text fields](https://m3.material.io/components/text-fields/overview), [Icon buttons](https://m3.material.io/components/icon-buttons/overview), [Bottom sheets](https://m3.material.io/components/bottom-sheets/overview).

### Stop

Both apps turn the send button into Stop while a question runs (accessibility label `general.cancel`). Stop cancels the request, removes the running exchange, and puts its question back in the composer. Leaving Ask cancels the same way, but discards the question. See *Platform differences*.

### Layout metrics

| | iOS | Android |
|---|---|---|
| Side insets | 16 pt | 16 dp |
| Between exchanges | 24 pt | 24 dp |
| Inside an exchange | 12 pt | 12 dp |
| Bubble padding | 14 × 9 pt | 14 × 10 dp |
| Composer | 44 pt tall at one line, 8 pt from the sheet's bottom safe area | 48 dp at one line, 8 dp above the IME or nav bar |
| Place rows | 10b's row, 44 pt minimum | 10b's row, 48 dp minimum |
| Follow-up rows | 44 pt | chips with 48 dp touch targets |

## Data

### Endpoints

| Call | Auth | Used for |
|---|---|---|
| `GET /ask/access` → `AskAccess` | Signed in | Offered, locked states, quota |
| `POST /ask` → `text/event-stream` | Signed in, Ask allowed | A question (*Streaming*) |
| `GET /search?…&autocomplete=true` | Optional | 12's suggestions; its `intent` places the Ask row |
| `GET /search?…&autocomplete=false` | Optional | 12's commit; its `intent` opens Ask on Return |
| `GET /users/me/preferences`, `PUT` with `{ ask }` | Signed in | The `ask` section (11b): read in 19, written in 19d |
| 10's place request | Optional | Opening a cited place |

- The server rate-limits every route to 600 requests a minute per client (`DEFAULT_RATE_LIMITS.api`). Ask's real limit is the monthly allowance.
- **Permissions:** none checked by the apps. The server derives access from `ask:trial`, `ask:basic` and `premium:ask` and reports it through `/ask/access`.

### Stored state

- Access: in memory per session (Ask store).
- Exchanges: in memory, for the conversation open now. 19d persists finished ones.
- Ask preferences: 11b's synced `ask` section, with the device's last copy as the default.

## Copy

Both apps reuse the web's keys (Android: `.` → `_`), English and Spanish, from `en-US.json` and `es-ES.json`. Every key below is already in both.

| Key | English |
|---|---|
| `ask.title` | Ask |
| `ask.placeholder` / `ask.followUp` | Ask a question / Ask a follow-up |
| `ask.starting` | Reading your question |
| `ask.trace.searchedFor` / `ask.trace.found` | Searched for {seconds}s / {count} found |
| `ask.error` / `ask.retry` | Couldn't answer that / Try again |
| `ask.empty.title` / `.description` | Nothing fits that yet / Try a wider area or fewer details |
| `ask.seeAll` | More nearby: {name} |
| `ask.sources` / `ask.followUps` | Sources / Follow-ups |
| `ask.notConfigured` | Ask isn't set up on this server |
| `ask.off.title` / `.action` | Ask is off / Turn on in settings |
| `ask.quota.title` / `.description` | You've used this month's questions / Ask again on {date}, or add your own key |
| `ask.locked.description` / `.addKey` | Or use your own OpenRouter account on any plan / Paste a key |
| `palette.commands.search.groups.ask` / `.askLast` | Ask / Ask |
| `general.cancel` | Cancel (Stop's accessibility label) |

## Components

### iOS

- `types/Ask.swift`: the server types as `Codable`; `AskEvent` decodes on `type` with an `.unknown` case.
- `lib/ask/`: `SseParser.swift`, `Mentions.swift`, `AskAccess.swift` (`isAskOffered`), `AskQuota.swift` (`formatResetDay`), `AskSkills.swift` (`turnQuestion`).
- `services/ask/AskService.swift` (`loadAccess`, `ask`, `cancel`), `AskContext.swift`; `lib/api/ApiClient.swift` gains `stream`.
- `stores/ask/AskStore.swift` (`@Observable`), the reducer as pure functions so it tests without the UI.
- `views/ask/AskView.swift`; `components/ask/`: `AskExchangeView`, `AskQuestionBubble`, `AskTrace`, `AskLoader`, `AskAnswerText`, `AskPlaceCard`, `AskReviewQuotes`, `AskSources`, `AskFollowUps`, `AskComposer`, `AskLockedView`.
- `components/map/AskReachLayer.swift`: `MLNShapeSource` with an `MLNFillStyleLayer` and an `MLNLineStyleLayer`.

### Android

- `types/Ask.kt`; `lib/ask/` (`SseParser.kt` for tests and fallback, `Mentions.kt`, `AskAccess.kt`, `AskQuota.kt`, `AskSkills.kt`).
- `services/ask/AskService.kt`, `AskStream.kt`, `AskContext.kt`; `stores/ask/AskStore.kt` (`StateFlow`, application scope).
- `views/ask/Ask.kt`; `components/ask/` mirroring iOS.
- `components/map/AskReachLayer.kt`: `GeoJsonSource`, `FillLayer`, `LineLayer`.

## Dependencies (outside the apps)

1. **From earlier phases:** 10 (seeding, `getPlaceRoute`, fit-bounds, padding), 10b (`PlaceCard` row), 11b (the `ask` preferences section), 12 (suggestions, `performSearch`'s match, the results layer and badge tap). 12b only for More nearby's filters.
2. **Android dependency:** `com.squareup.okhttp3:okhttp-sse` in `libs.versions.toml` on the existing `okhttp` version ref.
3. **No web or server changes** are needed for 19. Fixes for *Open questions* 1–3 belong on the web.

## Acceptance checks

1. **Tile.** A user with `ask:trial` sees the Ask tile; a server with no OpenRouter key shows none; turning Ask off on the web hides the tile after the next access load.
2. **Suggestion.** Typing "where can I get good ramen near me" puts the Ask row first; typing "starbucks" puts it last. Tapping it opens Ask with the question running.
3. **Return.** Committing "is there a quiet cafe to work from" opens Ask; back lands on the search results for it. With "Press Enter to ask" off, it lists results.
4. **Live trace.** While a question runs, the loader shows each step's label and a ticking time, and steps appear one by one; VoiceOver and TalkBack announce them. When it finishes, "Searched for Ns" collapses them.
5. **Answer.** "quiet coffee shops to work from" in uptown Charlotte shows a short answer with the cited names as tappable mentions, cards with reasons, badges on the map framed at zoom 16 or wider, and up to three follow-ups.
6. **Mention and card.** Tapping a mention or a card opens the place with its name at once; back shows the conversation, the badges and the same scroll position, with no new request.
7. **Follow-up.** Tapping a follow-up asks it below, dimming the earlier exchange; a seventh follow-up still succeeds (history trimmed to 12 turns).
8. **Reach.** "coffee within a 10 minute walk" shades the walking area in the accent colour under the badges, and the camera fits it.
9. **Sources and More nearby.** A question needing the web ("what's on at the Fillmore tonight") shows source capsules that open in the in-app browser. "best tacos" offers More nearby: Tacos (or the category's name), which opens category results.
10. **Push over.** Opening a place while a question runs, then going back, shows the finished answer, not a stuck loader.
11. **Stop.** Stop during a question removes it and puts the text back in the composer; no answer arrives later.
12. **Locked.** A user without any Ask permission on the system key sees the locked text and buttons. One past the monthly limit sees "You've used this month's questions" with the reset day; asking returns 429 and switches the page to that state.
13. **Errors.** With the network dropped mid-answer, the exchange shows Couldn't answer that and Try again, which asks again.
14. **Slow model.** A question whose model call takes 40 s between events still completes (no idle timeout under 120 s).
15. **Theme.** Switching to dark with an answer showing keeps the badges, reach and bubbles in the dark colours (Android: Wallpaper colours).
16. **Unit tests** port, with the web's cases: `sse-events` (split frames, multi-line data, unknown types), `mentions`, `ask-access`, `ask-quota`, `ask-skills`, the store reducer (`ask.store.test.ts`: step replace, draft set and drop, answer clears drafts, done only from running, error), the 12-turn history trim, and the Ask row's group choice.

## Screenshots

Phone portrait. Web references at 390 × 844 with the same account. Drive states with `--url`. For a running state, stall the stream after the second step (a debug proxy or `--ask-stall`). Each is paired with its web reference. The shots go in the PR or the agent's report.

| Name | State | Web |
|---|---|---|
| `light-ask-home` | Home, empty (no history until 19d) | `/ask` |
| `light-ask-running` | running, two steps | `/ask?q=quiet%20coffee%20shops%20to%20work%20from`, mid-answer |
| `light-ask-answer` | finished, half height | same, finished |
| `dark-ask-answer` | as above, dark | same |
| `light-ask-answer-map` | as above, at peek: badges and labels | same |
| `light-ask-trace-open` | finished, trace expanded | same, "Searched for" tapped |
| `light-ask-reach` | the travel-time area | `/ask?q=coffee%20within%20a%2010%20minute%20walk` |
| `light-ask-follow-up` | two exchanges, composer focused at full | the first, then a follow-up tapped |
| `light-ask-sources` | sources and More nearby | `/ask?q=best%20tacos%20open%20late` |
| `light-ask-error` | Couldn't answer that | point the app at a server that fails `/ask` |
| `light-ask-quota` | Quota used | an `ask:trial` account past 5 questions |
| `light-ask-locked` | Not permitted | an account with no Ask permission |
| `light-search-ask-suggestion` | `--search "where can I get good ramen near me"` | `/`, the same typed |

---

# Phase 19b · Asking about a place, and places found on the web

## Ask about this place

- **Where:** the place view's More menu (10), between Plan route and Suggest an edit: `ask.aboutPlace.action` with `MessageCircleQuestion`. Shown when the place has an `id` and Ask is offered (access loads with the place panel).
- **Opens** `/ask?place=<id>&name=<name>`.
- **The page with a subject** (`placeId`, or `lat` and `lng` without a `placeId`: `point = { lat, lng, name }`) and no `q`:
  - Clears the current conversation and loads access fresh.
  - Shows a heading, `ask.aboutPlace.title` ("Ask about {name}"), only when a name is known, then the composer with `ask.aboutPlace.placeholder` ("Good for working? Busy on weekends?"), focused, sheet at full.
  - The first question goes with `placeId` (or `point`), not as a follow-up. The server looks the place up (a `get_place` step with id `subject-place` shows first) before the model starts. Later questions are ordinary follow-ups.
  - **Try again** on that first exchange keeps its `placeId` or `point` (*Open questions* 7).
- **Native:** iOS adds a `Button` with `questionmark.bubble` to the place's More `Menu`. Android adds a `DropdownMenuItem` with `contact_support`. The subject heading is the page's heading (`.title3.bold()` / `titleMedium`), and the bubble design applies from the first question on.

## Find on the web (`find-on-web` skill)

- **The row** (`FindOnWebRow.vue`) in 12's results view, for **text** searches only, online, once the search has finished, and only while Ask is offered:
  - with no results, under the header in place of the empty state's body
  - with results, after the list
- **Row:** a globe icon; `place.unmapped.findOnWeb` ("Find "{query}" on the web") in medium weight over `place.unmapped.findOnWebHint` ("For places that aren't on the map yet") in secondary. 12's row metrics.
- **Opens** `/ask?q=<query>&skill=find-on-web`. The request carries `skill: 'find-on-web'`; the server writes the prompt. The exchange shows `ask.skills.findOnWeb` with a globe above the question, and its history turn reads `Find "<query>" on the web` (`turnQuestion`).

## Drafts (`draft` events)

- While a web lookup reads a business's site, the server sends its place as it fills in, keyed by lookup id. It has no geometry until its address is placed, and `null` drops it (the page fell through).
- Before the answer, drafts show as `PlaceCard` rows below the trace, **not tappable** (`navigate: false`), and those with a geometry show on the map and are framed. The answer, an error or `done` clears them.

## Opening a lone web-found place

When a question finishes (`running` → `done`) with exactly one cited place, and a `find_place_on_web` step completed, open that place straight away (seeded), as if its card were tapped. Back returns to the conversation.

## Not on the map yet (`UnmappedPlaceCard.vue`)

A place Ask found on the web that OpenStreetMap doesn't have yet carries `unmapped` (`tags`, `presetId`, `opensSoon?`, `replaces?`, `noteText`). Its id is `web/<id>`; 10's place request serves it for a day.

- **Shown** in the place view after the display chips, when `place.unmapped` is set, the place has no `externalIds.osm`, and it has a centre.
- **Title:** `place.unmapped.opensSoonTitle` when `opensSoon`, else `place.unmapped.title`.
- **Description:** `place.unmapped.replacesDescription` with `site` (the first source's name) and `former` when `replaces.formerName` is set, else `place.unmapped.description` with `site`.
- **Buttons** (deferred to OSM editing, *Scope*): **Update map** (`place.unmapped.update`, to `quickEditElement(replaces.type, replaces.id)?place=<id>`) when `replaces` is set, else **Add to map** (`place.unmapped.add`, to `quickEditNew?lat&lng&place=<id>`); and **Tell mappers** (`place.unmapped.note`, to `noteCreate?lat&lng&text=<noteText>&place=<id>`). Then `place.unmapped.autoNote` in caption text when the OpenStreetMap account is connected.
- **Native:** iOS: a `Section` in the place's inset-grouped details with the title in `.headline` and the description in `.subheadline` secondary; buttons `.bordered` with `mappin.and.ellipse` and `text.bubble`. Android: an `OutlinedCard` with a dashed-feel `outlineVariant` border, `titleSmall` and `bodyMedium`, a `FilledTonalButton` (`add_location_alt`) and a `TextButton` (`rate_review`).

## Copy

| Key | English |
|---|---|
| `ask.aboutPlace.action` / `.title` / `.placeholder` | Ask about this place / Ask about {name} / Good for working? Busy on weekends? |
| `ask.skills.findOnWeb` | Find on the web |
| `place.unmapped.findOnWeb` / `.findOnWebHint` | Find "{query}" on the web / For places that aren't on the map yet |
| `place.unmapped.title` / `.opensSoonTitle` | Not on the map yet / Opening soon, not on the map yet |
| `place.unmapped.description` / `.replacesDescription` | Found on {site}. Add it so others can find it too. / Found on {site}. The map still shows {former} at this address. Update it so others can find this place. |
| `place.unmapped.add` / `.update` / `.note` / `.autoNote` | Add to map / Update map / Tell mappers / If no one adds it by tomorrow, Parchment leaves mappers a note from your OpenStreetMap account. |

## Acceptance checks

1. **About a place.** More → Ask about this place on a café opens "Ask about <name>" with the composer focused; "good for working?" answers with a Checking details step first, about that café.
2. **Retry keeps the subject.** Failing that first question (network off) and tapping Try again asks about the same café.
3. **Find on the web.** Searching a business the map lacks shows Find "<name>" on the web under the empty results; tapping it shows the globe label, drafts filling in while it reads, then opens the place by itself when it's the only one.
4. **Card.** That place shows Not on the map yet with "Found on <site>", or the Update wording when it replaces an old element.
5. **Not offered.** With Ask turned off, neither the menu item nor the Find on the web row shows.

## Screenshots

| Name | State | Web |
|---|---|---|
| `light-ask-about-place` | the subject heading, composer focused | `/ask?place=<osm id>&name=<name>` |
| `light-ask-find-on-web` | drafts while reading | `/ask?q=<business>&skill=find-on-web`, mid-answer |
| `light-search-find-on-web` | the row under empty results | `/search?q=<business>` |
| `light-place-unmapped` | the card | the place that lookup opened |

---

# Phase 19c · Trips, routes and canvases in answers

## Proposed trip (`trip` event, `useAskTripPreview`)

When an answer recommends a way to get somewhere, a `trip` event arrives before `answer`: `from`, `to` (`AskEndpoint`: `lat`, `lng`, `name?`, `placeId?`, `here?`), `kind` (`bikeshare`, `transit`, `walking`, `biking`, `driving`, `rideshare`), `stops?` (with `minutes?`), `time?` (`departAfter` or `arriveBy`, ISO), `lines?`, and usually `plan` (`MultimodalTripResponse`) with `tripIndex`.

**Planning it the way Directions does** (when the current exchange's `trip` changes):

1. Clear Directions' trip, then set its waypoints:
   - `here: true` → a current-location waypoint at that point.
   - Otherwise, within 50 m of the current-location waypoint → that waypoint; else `{ lngLat, place: endpointPlace(endpoint) }` (port `endpointPlace`).
   - Each stop with `minutes` gets `timeConstraint: { mode: 'departAfter', dwellTime: minutes }` (14d). The destination with `time.mode === 'arriveBy'` gets `{ mode: 'arriveBy', time }`.
2. `departureTime` = `time.at` for `departAfter`, else now. If the selected mode isn't `multi` or `kind`, switch to `multi`.
3. With a `plan`, show it in Directions without a request (`showPlan`); without one, plan normally (`getDirections`).
4. Pick the trip: `trips[tripIndex]` when given, else `proposedTrip(trips, kind, lines)` (port with `ask-trip.test.ts`: the same lines first, plain transit for `transit`, else the kind, else the first). Store `plan = { trips, tripId }`, or `null` when none. Ignore the result if the exchange's trip changed meanwhile.
5. Draw only that trip on the map (14's `setVisibleTrips`).

**Leaving Ask** clears Directions' trip, unless going to Directions or a trip page.

**The card** (`AskTripCard.vue`), after the answer text:

- **Planning** (`plan` undefined): 14's `DirectionsLoading` in a row surface.
- **Planned:** `ask.trip.via` with each stop as an inline chip (pin, name or `ask.trip.stop`, and `· ask.trip.minutes` when set), then 14's `TripScheduleList` with just that trip, then **All ways to get there** (`ask.trip.allWays`, outlined, to `/directions`) and **Open trip** (`ask.trip.open`, filled, 14's `openTrip`).
- **Couldn't plan** (`null`): one button, `ask.trip.directionsTo` with `to.name`, else `ask.trip.directions`, with a corner-up-right icon, to `/directions`.

## Saved route (`route` event)

A route Ask saved to the library: 13e's route card for `route.id`, fetched by id when it isn't in the routes store yet. Tapping opens the route (13e).

## Saved canvas (`canvas` event)

A row: a `Map` icon in a muted circle, the canvas name, `ask.canvas.saved` ("Canvas in your library"), and a small **Open** button (`ask.canvas.open`) to `/canvases/<id>` (17b).

## Archived (`archived` event)

Set `archivedAt` (now, or `null` when restored) on the route or canvas with that id in the library store, if it's there. 13a's realtime updates arrive too; this keeps the change immediate.

## Native design

- **iOS:** the trip card is an inset card like the places card, with the schedule row from 14 and two buttons at its foot: `.bordered` All ways, `.borderedProminent` Open trip. The canvas row uses `map` in a `.fill.tertiary` circle and a `.bordered` `.small` Open.
- **Android:** an `OutlinedCard` with 14's schedule row, a `HorizontalDivider`, then an `OutlinedButton` and a `Button` end-aligned. The canvas row is a `ListItem`-style row with a `FilledTonalButton`.

## Copy

| Key | English |
|---|---|
| `ask.trip.directions` / `.directionsTo` | Directions / Directions to {name} |
| `ask.trip.allWays` / `.open` | All ways to get there / Open trip |
| `ask.trip.via` / `.stop` / `.minutes` | Via / Stop / {count} min |
| `ask.canvas.saved` / `.open` | Canvas in your library / Open |

## Acceptance checks

1. "How do I get to the airport by train" shows the answer, then a trip card whose row matches the line it names, the trip drawn on the map; Open trip opens 14b's page, and back keeps the trip on the map.
2. "Bike to Freedom Park and stop for coffee for 20 min" shows Via <café> · 20 min and plans through it.
3. Leaving Ask to the dashboard clears the trip from the map; going to All ways keeps it.
4. "Make me a 15 mile loop around the lake" shows the saved route card and a canvas row; Open opens the canvas.
5. "Archive that route" moves it to the Library's archive straight away.
6. **Unit tests:** `proposedTrip`, `endpointPlace`, the waypoint choice (50 m to current location).

## Screenshots

| Name | State | Web |
|---|---|---|
| `light-ask-trip` | trip card, half | `/ask?q=how%20do%20I%20get%20to%20the%20airport%20by%20train` |
| `light-ask-trip-map` | at peek, the trip drawn | same |
| `light-ask-route-canvas` | route card and canvas row | `/ask?q=make%20me%20a%2015%20mile%20bike%20loop` |

---

# Phase 19d · History and Settings → Ask

## Saved conversations (`ask-history.service.ts`)

- **Storage:** one personal blob, type `ask-threads`, end-to-end encrypted like 13d's recents (13's personal blob, the recents store with `maxEntries: 100` and identity `thread.id`). `GET` / `PUT` / `DELETE /users/me/blobs/ask-threads` (`library:read` / `library:write`).
- **Load:** when Home or Settings → Ask opens: hydrate the blob (a failure keeps the local copy), drop expired threads, publish newest first.
- **Record** after each answer, when `saveHistory` is on and the thread has at least one finished exchange (`savedThread`, port with its test):
  - `title`: the first question; `at`: now; `createdAt`: the thread's.
  - Only finished exchanges, each with its places compacted (`compactPlace`: id, external ids, name, type, icon, geometry, address, phone, website, hours, ratings, summary, timezone, sources, dates; no photos, reviews or widgets) and reasons kept, quotes dropped; `reach` and `plan` dropped; a trip kept as its ends (`from`, `to`, `kind`, `stops`, `time`, `lines`) with `plan: null`, so it's planned again on reopening.
  - On the thread's first answer, also record it in Recents (13d): `{ kind: 'ask', query: title, threadId, iconName: 'MessageCircleQuestion' }`.
- **Expiry** (`isThreadExpired`): a thread last used more than `keepDays` days ago is dropped on every publish; `0` keeps it.
- **Remove** one thread: drop it and its Recents entry. **Clear:** delete the blob and every Ask recent.
- Offline, or with keys not ready, the list stays the local copy and syncs next time (13d's rules).

## Home with history (`AskThreadList.vue`)

- The composer, then the threads grouped by when they were last used (`threadGroups`, port with its test): `today`, `yesterday`, `week` (the 5 days before), `month` (to 29 days), `older`, headed `ask.history.groups.*`.
- **Row:** the title (one line, medium) and the time on the right: clock time for Today and Yesterday, weekday for This week, else month and day, in the user's locale. Under it, the last exchange's answer text, one line, secondary.
- **Tap** opens `/ask?thread=<id>`: restores the thread (`askStore.restore`) without asking anything. Its trip (19c) is planned again. A thread id that isn't found falls back to asking the route's `q`, if any.
- **Remove:** `ask.history.remove`.
- **Empty:** `ask.history.empty` ("No conversations yet"); with saving off, `ask.history.off.title` with an outlined small `ask.history.off.action` → Settings → Ask.
- Opening Home cancels any question and clears the conversation and the trip.
- Follow-ups in a restored thread go into the same thread and update it.

## Recents

- Ask recents show in 12's empty-query Recents with `MessageCircleQuestion` and the question. Tapping opens `/ask?q=<query>&thread=<threadId>` (`recentSearchRoute`), which restores the thread.
- 13d's "shown like a text search" interim ends here.

## Settings → Ask (`AskPage.vue`)

Every change saves optimistically (`useAskSettingsService.update`): apply locally, `PUT /users/me/preferences { ask: patch }` (merged server-side), adopt the response; on failure revert and show `settings.ask.saveFailed`. Changing `enabled` reloads access fresh.

| Section | Row | Control | Shown |
|---|---|---|---|
| `settings.ask.title` | `settings.ask.enabled.title` / `.description` (`MessageCircleQuestion`) | switch `enabled` | always |
| | `settings.ask.suggest.title` / `.description` (`CornerDownLeft`) | switch `suggest` | when enabled |
| `settings.ask.data.title` | `settings.ask.shareLocation.title` / `.description` (`LocateFixed`) | switch `shareLocation` | when enabled |
| | `settings.ask.webSearch.title` / `.description` (`Globe`) | switch `webSearch` | when enabled |
| `settings.ask.history.title` | `settings.ask.history.save.title` / `.description` (`History`) | switch `saveHistory` | when enabled |
| | `settings.ask.history.keep.title` / `.description` (`Timer`) | picker `keepDays`: 1, 7, 30, 90, 365, 0 as `settings.ask.history.keep.options.<n>` | when saving |
| | `settings.ask.history.clear.title` with `.description` counting saved threads (`Trash2`) | **See all** (`settings.ask.history.see`, to `/ask`) and destructive **Clear history** (`.clear.action`, disabled with none), which confirms with `.confirmTitle`, `.confirmDescription` and `.action` | when enabled |
| `settings.ask.key.title` | `settings.ask.key.item` / `.description` (`KeyRound`) | **Manage** (`settings.ask.key.action`) → Integrations | when enabled |
| `settings.ask.usage.title` | `AskUsageSection` | below | when enabled and on the system key with a limit, or past it |

- **Usage** (`AskUsageSection.vue`): loads access fresh on open. Shows `used` in semibold with `ask.usage.of` ("of {limit} questions") and `ask.usage.resets` with the reset day, over a thin meter (`ask.usage.questions` as its accessibility label) in the accent colour, turning to the error colour at 90 %. Past the limit, `used` = `limit`.
- 11's page title for Ask is `settings.ask.title`.

## Native design

- **iOS:** Home's list is a plain `List` with section headers and 44 pt two-line rows (`.body` medium title, `.subheadline` secondary snippet, `.footnote` time). Remove is a trailing destructive **swipe action**, as Messages deletes a conversation. Settings → Ask is a `Form` with `Toggle`s, a `Picker` (`.menu`) for Keep for, a `ProgressView(value:)` for usage, and the clear confirmation as a `.confirmationDialog` with a destructive button.
- **Android:** Home's rows are 56 dp two-line rows (`bodyLarge` title, `bodyMedium` snippet, `labelMedium` time) with a trailing `IconButton(close)` for Remove, under `labelMedium` group headers. Settings → Ask uses 11's `SettingsSection` with `Switch`es, an `ExposedDropdownMenuBox` for Keep for, a `LinearProgressIndicator` (M3 Expressive, wavy off) for usage, and an `AlertDialog` for the confirmation.
- Opening a thread is a push from its row (00c).

## Copy

| Key | English |
|---|---|
| `ask.history.groups.today` / `.yesterday` / `.week` / `.month` / `.older` | Today / Yesterday / This week / This month / Earlier |
| `ask.history.empty`, `ask.history.remove` | No conversations yet, Remove |
| `ask.history.off.title` / `.action` | History is off / Turn on |
| `ask.usage.of` / `.resets` / `.questions` | of {limit} questions / Resets on {date} / Questions this month |
| `settings.ask.*` | as in the table above (all present in both locales) |

## Acceptance checks

1. Asking two questions in separate conversations lists both under Today on Home, newest first, with the answer snippet; they appear on the web too.
2. Opening one restores it without a request; a follow-up appends to it and moves it to the top.
3. The first question appears in search Recents; tapping it reopens the conversation.
4. Removing a conversation removes its recent. Clear history empties both, on every device.
5. With Keep for set to 1 day, a conversation last used two days ago is gone the next time Home opens.
6. Turning Save conversations off shows History is off with Turn on, and new questions aren't saved.
7. Turning Use Ask off hides the tile, the Ask row and the place menu item at once; it reaches the web through 11b.
8. On the system key, This month shows the count and reset day, and the meter turns red at 90 %.
9. A save that fails (server down) reverts the switch and shows Couldn't save that setting.
10. **Unit tests:** `savedThread` (compaction, trip ends, finished only), `isThreadExpired`, `threadGroups`, and the history service's record, remove and clear against a fake blob store.

## Screenshots

| Name | State | Web |
|---|---|---|
| `light-ask-history` | Home with Today and Yesterday groups | `/ask` |
| `dark-ask-history` | as above, dark | same |
| `light-ask-history-off` | History is off | `/ask` with saving off and none saved |
| `light-settings-ask` | Settings → Ask on the system key | `/settings/ask` |
| `dark-settings-ask` | as above, dark | same |

---

# Phase 19e · Connect OpenRouter

The web lets a user connect their own OpenRouter account in one step with OAuth PKCE, so Ask runs on their key on any plan.

## Flow (`openrouter-connect.service.ts`, port `openrouter-pkce.ts` with its test)

1. **Start** (the **Connect OpenRouter** button, `ask.connect.action`, on the Quota used and Not permitted states):
   - `verifier` = 32 random bytes, base64url; `state` = 16 random bytes, base64url; `challenge` = base64url(SHA-256(verifier)).
   - Keep `{ verifier, state, returnTo }` until the callback, persisted so it survives the app being killed while the browser is open; cleared on use. `returnTo` is the current Ask route.
   - Open `https://openrouter.ai/auth?callback_url=<callback>&code_challenge=<challenge>&code_challenge_method=S256&state=<state>&key_label=Parchment` in the system auth browser.
2. **Callback** at `<web origin>/connect/openrouter?code=…&state=…` (`AppRoute.connectOpenrouter`): show a spinner with `ask.connect.connecting`.
   - A missing `code`, or `state` not matching, fails.
   - `POST https://openrouter.ai/api/v1/auth/keys { code, code_verifier, code_challenge_method: 'S256' }` straight from the device; the response's `key` is the user's new OpenRouter key.
   - Save it: `POST /integrations { integrationId: 'openrouter', config: { apiKey: key }, capabilities: [{ id: 'languageModel', active: true }], scope: 'user' }` (needs `integrations:write:user`).
   - Clear the cached access and go to `returnTo` (replacing the callback route), which loads access fresh and asks the pending question.
   - **Failed:** error state `ask.connect.failed` with a small outlined `ask.locked.addKey` → Integrations.
3. The key never leaves the device except to OpenRouter and our server.

## Native

- **iOS:** `ASWebAuthenticationSession` with `callback: .https(host: <web host>, path: "/connect/openrouter")` (iOS 17.4+) and `prefersEphemeralWebBrowserSession = false`, so a user already signed in to OpenRouter in Safari isn't asked again. The session hands the callback URL back directly; no universal link needed. Needs `webcredentials:<web host>` in the associated domains, next to 13h's `applinks:`.
- **Android:** a Custom Tab, with `/connect/openrouter` added to 13h's verified App Link `intent-filter` for the web host, routed by `RoutePath` to `ConnectOpenRouter`. The pending `{ verifier, state, returnTo }` lives in `SharedPreferences` (or DataStore) because the process may die while the tab is open.
- **Only on the hosted server.** The callback must be a web origin the app claims. On a self-hosted server, hide Connect and leave Paste a key. See *Platform differences*.

## Copy

| Key | English |
|---|---|
| `ask.connect.action` / `.connecting` / `.failed` | Connect OpenRouter / Connecting OpenRouter / Couldn't connect OpenRouter |
| `ask.locked.addKey` | Paste a key |

## Acceptance checks

1. On a free account past its trial, Connect OpenRouter opens OpenRouter's sign-in, and returning lands back on the question, which then runs on the user's key (Settings → Ask shows no usage meter).
2. Cancelling the browser leaves the locked state as it was.
3. A tampered `state` shows Couldn't connect OpenRouter.
4. Android: killing the app while the Custom Tab is open, then finishing sign-in, still completes.
5. On a self-hosted server, Connect isn't shown.

## Screenshots

| Name | State | Web |
|---|---|---|
| `light-ask-connecting` | the callback spinner | `/connect/openrouter?code=…&state=…` |
| `light-ask-connect-failed` | the failure | `/connect/openrouter` with no code |

---

## Platform differences

- **Conversation as bubbles.** The web shows each question as a bold heading and the answer as plain text. Both apps show the question as the user's own trailing bubble and the answer leading, full width, as Messages and Apple Intelligence (iOS) and Google Messages (Android) lay out a conversation ([HIG Generative AI](https://developer.apple.com/design/human-interface-guidelines/generative-ai), [M3 Chips](https://m3.material.io/components/chips/guidelines)). Content, order and copy are unchanged.
- **Composer at the bottom, growing to five lines.** The web's composer is one line, at the top on Home. The apps pin it to the bottom on every Ask page, as chat apps do, so the keyboard sits under it. Home doesn't focus it on open, because the keyboard would cover the history.
- **Stop.** The web disables its composer while answering and offers no way to stop. Both apps offer Stop, which removes the running question and returns its text to the composer. HIG's [Progress indicators](https://developer.apple.com/design/human-interface-guidelines/progress-indicators) says to let people cancel a long process when possible. Uses `general.cancel` as its label, so no new string.
- **Mentions are links, not chips.** SwiftUI `Text` and Compose text can't inline a bordered chip that wraps with the line. Mentions are tinted, semibold runs with an inline pin, still tappable and in the same place.
- **Follow-ups on Android are suggestion chips,** M3's chip for suggested responses. iOS keeps the web's rows with a turn-down arrow.
- **Remove a conversation:** a swipe action on iOS (as Messages); a trailing × on Android, as the web shows on touch screens.
- **Sources open in-app** (`SFSafariViewController`, Custom Tabs); the web opens a new tab.
- **Keeps running under a pushed view.** The web cancels the question when a place opens over Ask (*Open questions* 1); the apps keep it running and cancel only when Ask closes.
- **History is trimmed to 12 turns** before sending; the web sends them all (*Open questions* 2).
- **Composer input is capped at 500 characters,** the server's limit (*Open questions* 3).
- **Try again keeps the place** a first about-a-place question was asked with (*Open questions* 7).
- **Connect OpenRouter is offered only on the hosted server,** where the app can claim the callback origin; elsewhere only Paste a key shows.
- **No hover highlighting, no Tab to Ask, no palette command.** Touch only.
- **Android streams without `okhttp-sse`.** The spec's *Android* section names it; the app reads the body through the ported `SseParser` instead, so the shipped parser is the tested one. Behaviour (timeouts, cancel, error bodies) is as specced.
- **Android's places card is `surfaceContainer`,** one step above the sheet's `surfaceContainerLow`; the specced `surfaceContainerLow` disappears into the sheet.

## Open questions

1. *(Settled by 30: leaving Ask no longer cancels.)* **A question cancelled by leaving Ask stays "running" forever on the web.** `Ask.vue`'s `onUnmounted` calls `askService.cancel()`. On mobile, opening a cited place unmounts Ask, and the abort is swallowed (`if (!signal.aborted) askStore.fail(…)`), so the exchange keeps `status: 'running'`. Coming back finds it current (`isCurrent`), so the loader spins forever and the composer stays disabled. The apps keep the question running under pushed views. The web should keep it running too, or mark an aborted exchange as failed.
2. **A seventh follow-up fails on the web.** `askStore.history` sends every finished exchange as two turns, and the server rejects more than 12 (`maxItems: 12`) with a 422, so the 7th follow-up in a thread returns "Couldn't answer that" every time. The apps send the last 12 turns. Trim in `history`, or raise the server limit.
3. **Questions over 500 characters fail with a validation error.** `AskComposer` has no `maxlength`, and the server's `minLength: 1, maxLength: 500` returns a 422 whose message is a raw validation string. Add `maxlength="500"` on the web.
4. **Failed and cancelled questions use up the allowance.** The controller records usage after the stream closes whether the run answered, errored or was aborted by the client. On a 5-question trial, two server errors cost two questions. Count only answered questions?
5. **Markdown in answers.** The prompt asks for at most two short sentences, and both web and apps render the text as plain text. A model that slips in `**bold**` or a list shows the markup. Strip it on the server, or render a small Markdown subset on all three clients?
6. **Step labels aren't localised.** Each tool's `label` is hard-coded English on the server ("Searching", "Checking details", …), so Spanish users see English steps under Spanish chrome, and the apps can only show what arrives. Thirteen tools (`create_route`, `save_place`, `transit_line`, …) also have no icon in `TOOL_ICONS` and show a magnifier. Localise labels by `Accept-Language` and complete the icon map.
7. **Try again drops the place.** `Ask.vue`'s `retry()` calls `ask(question, context, { followUp, skill })` without `placeId` or `point`, so retrying a failed first "Ask about this place" question asks it with no subject. The apps keep the subject.
8. **No heartbeat on the stream.** The server writes nothing while the model works, up to 60 s per call. Proxies and mobile networks commonly cut idle connections at 30–60 s. A `: ping` comment every 15 s would make long questions reliable on all clients. The apps already ignore comment lines.
9. **Dead key.** `ask.searches` ("1 search | {count} searches") is in both locales but nothing uses it. Delete it.
10. **Connect OpenRouter doesn't check `integrations:write:user`.** A user without it completes OpenRouter's sign-in, and the key exchange then fails at `POST /integrations` with a 403, showing only "Couldn't connect OpenRouter". Hide the button without the permission? The apps follow the web until decided.
11. **OpenRouter's callback rules.** The apps rely on OpenRouter accepting the hosted web origin's `/connect/openrouter` as `callback_url`, as the web does. Confirm that OpenRouter's PKCE flow doesn't also accept a custom scheme (`parchment://`). A custom scheme would let self-hosted servers offer Connect too.
