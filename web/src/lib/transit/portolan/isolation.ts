import { routeFilterExpr, type Expr } from './expressions'

/** How much wider the isolated route draws than its class width. */
export const ISOLATION_WIDTH = 2.0
/** How much thinner the rest of the network draws beside it. */
export const ISOLATION_THIN = 0.65
/** How much of a ribbon survives where a building stands in front of it. */
export const OCCLUDED_OPACITY = 0.28

/** What the ribbons step back for. */
export interface IsolationView {
  /** The isolated route's token, or null for the whole network. */
  route: string | null
  /** A separate line is drawing the route's real geometry, so its tile ribbon dims with the rest. */
  overridden: boolean
  networkDimmed: boolean
  /** Opacity multiplier for what is stepped back. */
  dim: number
  /** The hour the isolated route is judged awake at. */
  at: Date
}

/** A ribbon's opacity with the dim folded in per feature: one layer carries every route in its band. */
export function isolationOpacity(base: Expr, ghost: boolean, view: IsolationView): Expr {
  const occluded: Expr = ghost ? ['*', base, OCCLUDED_OPACITY] : base
  if (!view.route) return view.networkDimmed ? ['*', occluded, view.dim] : occluded
  if (view.overridden) return ['*', occluded, view.dim]
  return ['*', occluded, ['case', routeFilterExpr(view.route, view.at), 1, view.dim]]
}

/** Applies `each` to every output of a top-level zoom interpolate, which may not be nested inside another expression. */
function mapZoomOutputs(base: Expr, each: (out: Expr) => Expr): Expr {
  if (!Array.isArray(base)) return each(base)
  // An unrecognised shape is left alone: an unboosted ribbon beats a missing one.
  if (base[0] !== 'interpolate') return base
  const out: Expr[] = base.slice(0, 3)
  for (let i = 3; i < base.length; i += 2) out.push(base[i], each(base[i + 1]))
  return out
}

/** A ribbon's width, boosted for the isolated route and thinned for the rest. */
export function isolationWidth(base: Expr, view: IsolationView): Expr {
  if (!view.route) return base
  const boost: Expr = view.overridden
    ? ISOLATION_THIN
    : ['case', routeFilterExpr(view.route, view.at), ISOLATION_WIDTH, ISOLATION_THIN]
  return mapZoomOutputs(base, out => ['*', out, boost])
}

/** A ribbon's lateral offset, zeroed for the isolated route so it sits on its own centreline. */
export function isolationOffset(base: Expr, view: IsolationView): Expr {
  if (!view.route || base === undefined || view.overridden) return base
  const route = view.route
  return mapZoomOutputs(base, out => ['case', routeFilterExpr(route, view.at), 0, out])
}
