import { onScopeDispose, watch } from 'vue'
import type { Map as MaplibreMap } from 'maplibre-gl'
import { api } from '@/lib/api'
import { MapEngine } from '@/types/map.types'
import { useMapStore } from '@/stores/map/map.store'
import { useGuidanceStore } from '@/stores/guidance/guidance.store'
import { maneuverKind } from '@/lib/directions/maneuver'
import { bearingAt, pointAt } from '@/lib/guidance/nav-route'
import { lanePlan, type RoadGlyph } from '@/lib/guidance/lanes'
import { travelModeAt } from '@/lib/guidance/guidance-display'
import { fetchRoadGlyphs, roadGlyphsNear } from '@/services/guidance/lane-guidance.service'

/** Read the lanes once the turn is this close, so its tiles are in. */
const LOOK_WITHIN_METERS = 800
const APPROACH_METERS = 20
const RETRY_MS = 2000

/** Works out the lanes for each upcoming turn of a drive from the arrows painted before it. */
export function useLaneGuidance() {
  const guidance = useGuidanceStore()
  const strategy = useMapStore().getMapStrategy()
  const map = strategy?.mapInstance as MaplibreMap | undefined
  const onRessel = strategy?.options.engine === MapEngine.RESSEL
  const tileRoot = `${api.defaults.baseURL}/proxy/barrelman`
  const tried = new Map<number, number>()
  let triedOn = guidance.route

  const stop = watch(
    () => guidance.progress,
    progress => {
      const route = guidance.route
      const next = progress?.next
      if (!(map?.style || onRessel) || !route || !next || progress.distanceToNext == null || progress.distanceToNext > LOOK_WITHIN_METERS) return
      if (guidance.lanePlans.has(next.index) || travelModeAt(route, next.startDistance) !== 'driving') return
      if (route !== triedOn) tried.clear()
      triedOn = route
      const last = tried.get(next.index)
      if (last && Date.now() - last < RETRY_MS) return
      tried.set(next.index, Date.now())
      const at = pointAt(route, next.startDistance)
      const bearing = bearingAt(route, Math.max(0, next.startDistance - APPROACH_METERS))
      const use = (glyphs: RoadGlyph[]) => {
        const plan = lanePlan(glyphs, at, bearing, maneuverKind(next.instruction))
        if (plan) guidance.setLanePlan(next.index, plan)
      }
      if (!onRessel) return use(roadGlyphsNear(map!, at))
      // One answer is enough: these are whole tiles, not those that happen to be loaded.
      tried.set(next.index, Infinity)
      void fetchRoadGlyphs(tileRoot, at).then(glyphs => {
        if (guidance.route !== route) return
        if (glyphs) use(glyphs)
        else tried.set(next.index, Date.now())
      })
    },
  )

  onScopeDispose(stop)
}
