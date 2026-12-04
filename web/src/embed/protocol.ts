/**
 * The embed's contract with the page that frames it.
 *
 * Two halves. The URL sets the opening shot, so the frame draws something
 * sensible before any script on the host has run:
 *
 *   /embed.html?lng=-73.98&lat=40.75&zoom=15&pitch=60&bearing=-20
 *     &theme=dark|light&projection=globe|mercator&terrain=1&objects=1
 *     &interactive=0&pois=1&layers=default:group:cycling,…
 *
 * What it draws is the app's map exactly: the same engine, settings, style,
 * palette and layer library a newly signed-up user starts with. `layers`
 * turns on layers or groups from that library by id (see the server's
 * constants/default-layers), as the app's layer picker would.
 *
 * After that, the host drives it with `postMessage`, and the embed answers
 * the same way. Messages from origins not in `EMBED_ORIGINS` are ignored, and
 * the embed only ever posts to the origin that framed it.
 *
 * A second mode renders one of the app's components instead of the map,
 * for the host to frame beside its copy:
 *
 *   /embed.html?view=component&name=departures&theme=light
 *
 * See `components.ts` for what is available. It reports `ready`, then `size`
 * whenever its height changes.
 *
 * A component about a trip shows the host's city: with `near=lat,lng,Name`
 * in its address it waits for the host's plans for that city (`live-data`)
 * rather than its fixture. It reports what it shows (`plan`) and what the
 * reader is pointing at in it (`trip-focus`), for the host to hand to a map frame beside it (the `trips`
 * and `show-trips` commands), where the app draws them as it draws its own.
 * A component about places nearby does the same with what it found
 * (`places`, `place-focus`; the `places` and `hover-place` commands).
 *
 * This file is the whole protocol. Copy it as-is into a host that wants the
 * types.
 */

export interface EmbedCamera {
  center?: [number, number]
  zoom?: number
  pitch?: number
  bearing?: number
  /** Insets, in px: the view is centred in what is left, as in MapLibre. */
  padding?: { top?: number; bottom?: number; left?: number; right?: number }
}

export interface EmbedOverlay {
  /** Unique per overlay; replaces any overlay already using it. */
  id: string
  /** Drawn as GeoJSON source `embed-overlay:<id>`. */
  data: GeoJSON.FeatureCollection
  /**
   * MapLibre layer specs. `source` is filled in for each layer, so only the
   * styling is needed. Layers can also name `openmaptiles` (or any other
   * basemap source) explicitly to restyle the map's own data.
   */
  layers: Record<string, unknown>[]
}

/**
 * Trips as the app's directions list holds them (`TripsResponse`): what a
 * component planned, for a map to draw. Opaque to the host, which only passes
 * it on. Dates may arrive as ISO strings.
 */
export type EmbedPlan = Record<string, unknown> & { trips: { id: string }[] }

/** A place as the app holds it (`Place`): opaque to the host, which only passes it on. */
export type EmbedPlace = Record<string, unknown> & { id: string }

/**
 * The host's plans for its story's city: the planner's answers as it gives
 * them, for the components to map as the app does. `live` false: a recording
 * of the city (the host's fallback), its times moved up to now.
 */
export interface EmbedLivePlans {
  live: boolean
  city: string
  pair: {
    city: string
    origin: { name: string; lat: number; lng: number }
    destination: { name: string; lat: number; lng: number }
  }
  directions: unknown
  transit: unknown
  /** By amenity preset, nearest first, around the pair's destination. */
  places: Record<string, { place: Record<string, unknown>; meters: number }[]>
}

/** A rectangle in the frame's own pixels. */
export interface EmbedRect {
  x: number
  y: number
  width: number
  height: number
}

/** How a map frames the trips it shows. */
export type EmbedTripFrame = 'trips' | 'first-leg'

/** Host → embed. */
export type EmbedCommand =
  | {
      type: 'camera'
      /** `fly` arcs out and back in, for long hops; `ease` glides; `jump` cuts. */
      mode: 'fly' | 'ease' | 'jump'
      camera: EmbedCamera
      /** ms; ignored for `jump`. */
      duration?: number
      /** Echoed back in `arrived`, so the host knows which move finished. */
      id?: string
    }
  | { type: 'theme'; theme: 'light' | 'dark' }
  | { type: 'projection'; projection: 'globe' | 'mercator' }
  | { type: 'overlay'; overlay: EmbedOverlay }
  | { type: 'clear-overlay'; id: string }
  /**
   * Show and hide layers or layer groups from the app's default library, by
   * template id — `default:group:cycling`, `default:group:transit`, … The
   * app's own layers, styled as the app styles them.
   */
  | { type: 'layers'; show?: string[]; hide?: string[] }
  /**
   * Fetch, ahead of time, what a later shot will draw, so arriving is
   * instant rather than a city assembling itself: the tiles of every source
   * a visible layer draws, over the shot's footprint (its pitch and bearing
   * included) at the zooms the map loads there, the terrain, tunnel cuts and
   * landmark models. Successive preloads over one place are taken as a
   * descent, and the zooms between them are filled in too. Starts once the
   * map is idle, at low priority. Warms the HTTP cache only.
   *
   * `layers`: ids from the default library that will be on by then but are
   * not yet (`default:group:transit`), so their data is fetched as well.
   */
  | { type: 'preload'; camera: EmbedCamera; layers?: string[] }
  | { type: 'stop' }
  /**
   * Draw a plan's trips as the app draws them — route lines, the origin and
   * destination pins — showing `show` and framing them in the part of the
   * map nothing covers (see `obstruction`), turned to run along it, at
   * `pitch` (default: the current one). Replaces any plan drawn before.
   * `jump` frames without animating.
   */
  | {
      type: 'trips'
      plan: EmbedPlan
      show: string[]
      frame?: EmbedTripFrame
      jump?: boolean
      pitch?: number
      /** How long the camera takes to frame them, ms. */
      duration?: number
      /**
       * Draw the shown trips' lines in along their length, starting this many
       * ms from now (the lines are the app's own, their data revealed bit by
       * bit). Left out, they appear whole.
       */
      reveal?: number
    }
  /**
   * Which of the drawn plan's trips to show, as hovering a trip in the app's
   * list does. The camera moves only if they are not all in view already, or
   * the framing asked for changes.
   */
  | { type: 'show-trips'; ids: string[]; frame?: EmbedTripFrame; pitch?: number }
  /** Take the plan off the map: its lines and its pins. */
  | { type: 'clear-trips' }
  /**
   * Places a search found, drawn as the app draws its search results — each
   * a marker in its category's colour, `hovered` raised — around `center`
   * (where the search was made), and framed like trips. Replaces any drawn before.
   */
  | { type: 'places'; places: EmbedPlace[]; center: [number, number]; hovered?: string | null; pitch?: number; duration?: number }
  /** Which of the drawn places the reader is pointing at, as hovering a result in the app does. */
  | { type: 'hover-place'; id: string | null }
  /** Take the places off the map. */
  | { type: 'clear-places' }
  /**
   * Warm a scene the host will show later: the tiles where the camera will
   * be once it frames these trips (`plan`, `show`) or places (`places`,
   * `center`) in `free`, at `pitch`. Fetched at low priority, like `preload`.
   */
  | {
      type: 'preload-scene'
      plan?: EmbedPlan
      show?: string[]
      frame?: EmbedTripFrame
      places?: EmbedPlace[]
      center?: [number, number]
      free?: EmbedRect | null
      pitch?: number
    }
  /**
   * To a component: the host's plans for the one city its story is told in
   * (see `EmbedLivePlans`). A component with `near` in its address waits for
   * this and never asks the API itself.
   */
  | { type: 'live-data'; plans: EmbedLivePlans }
  /**
   * The part of the frame the host has covered (a panel over the map), as
   * the app's own panels cover its map: trips are framed in what is left.
   * `null` when nothing covers it.
   */
  | {
      type: 'obstruction'
      rect: EmbedRect | null
      /**
       * Or the part of the frame left open, named outright — for a host whose
       * panels cover more than one side (copy above, a sheet below).
       */
      free?: EmbedRect | null
    }
  /**
   * How much the basemap shows, as the app's map settings switch it: shop
   * and place badges (`pois`), transit stops' and lines' names (`transit`),
   * the 3D objects — trees, landmark models (`objects`), street names
   * (`roads`) and the names of places — cities, neighbourhoods (`places`). A quieter map
   * under something the host draws on it.
   */
  | { type: 'map-detail'; pois?: boolean; transit?: boolean; objects?: boolean; roads?: boolean; places?: boolean }
  /**
   * Say `ready` again if the map has loaded. For a host whose frame starts
   * loading with its page, before the page's script is listening: the first
   * `ready` may have gone unheard.
   */
  | { type: 'hello' }

/** Embed → host. */
export type EmbedEvent =
  | { type: 'ready' }
  /** A component view's rendered height, so the host can size its frame. */
  | { type: 'size'; height: number }
  /**
   * A wheel turned over a component frame, in pixels. A frame swallows the
   * wheel — the page around it does not scroll, and Safari will not hand it
   * on — so the component passes it to the host to scroll by.
   */
  | { type: 'wheel'; deltaX: number; deltaY: number }
  | { type: 'arrived'; id?: string; camera: Required<Omit<EmbedCamera, 'padding'>> }
  | { type: 'error'; message: string }
  /**
   * A component's trips, planned: live where the reader is (`live`), or its
   * fixture city's when that could not be done. `origin` and `destination`
   * name the two ends; `center` is the middle of the plan, [lng, lat].
   */
  | {
      type: 'plan'
      plan: EmbedPlan
      show: string[]
      live: boolean
      city: string
      origin: string
      destination: string
      center: [number, number]
      frame?: EmbedTripFrame
    }
  /**
   * The trips the reader is pointing at in a component — a hovered row, the
   * route a preference picks — or the plan's default when nothing is.
   */
  | { type: 'trip-focus'; ids: string[]; frame?: EmbedTripFrame }
  /**
   * What a component's search found, nearest first, around `center`
   * ([lng, lat]) — live where the reader is, or its fixture city's.
   * `near` names where, as the component says it.
   */
  | { type: 'places'; places: EmbedPlace[]; center: [number, number]; live: boolean; city: string; near: string }
  /** The place the reader is pointing at in a component's results, or none. */
  | { type: 'place-focus'; id: string | null }

/** Every message carries this, so neither side mistakes another script's traffic for its own. */
export const EMBED_CHANNEL = 'parchment-embed'

export type Envelope<T> = T & { channel: typeof EMBED_CHANNEL }

/**
 * Who may drive the embed. Production is parchment.app; the local entries are
 * the landing page's dev server. Extend with `VITE_EMBED_ORIGINS`
 * (comma-separated) for previews.
 */
export const EMBED_ORIGINS: string[] = [
  'https://parchment.app',
  'https://www.parchment.app',
  'http://localhost:3000',
  ...(import.meta.env.VITE_EMBED_ORIGINS ?? '').split(',').map((s: string) => s.trim()).filter(Boolean),
]
