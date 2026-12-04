// Owns the running GuidanceEngine. Renderers pull `sample()` once per frame;
// nothing here is reactive per frame.

import { readonly, shallowRef } from 'vue'
import { GuidanceEngine, type PuckState } from '@/lib/guidance/guidance-engine'
import type { NavRoute } from '@/lib/guidance/nav-route'
import { startPositionSource, type PositionSource } from './position-source'
import { PRECISE_INTERVAL_MS } from '@/lib/guidance/gps-cadence'

let engine: GuidanceEngine | null = null
let source: PositionSource | null = null
const fixInterval = shallowRef(PRECISE_INTERVAL_MS)
let lastSample: { t: number; puck: PuckState | null } | null = null
export const FRAME_SEC = 0.008
let frameIntervalMs = 0
let frameFloorMs = 0
let lastFrameMs = -Infinity
let frameDecision: { at: number; due: boolean } = { at: NaN, due: true }
const active = shallowRef(false)
const HIDDEN_RECHECK_MS = 1000

function nowSec(): number {
  return Date.now() / 1000
}

export const guidanceEngine = {
  active: readonly(active),

  start(route: NavRoute): void {
    this.stop()
    const instance = new GuidanceEngine(route)
    engine = instance
    fixInterval.value = PRECISE_INTERVAL_MS
    source = startPositionSource({
      onFix: fix => instance.pushFix(fix, nowSec()),
      onMotion: sample => instance.pushMotion(sample),
    }, fixInterval.value)
    active.value = true
  },

  stop(): void {
    source?.stop()
    source = null
    engine = null
    lastSample = null
    active.value = false
  },

  setRoute(route: NavRoute): void {
    engine?.setRoute(route)
  },

  hold(s: number | null): void {
    engine?.hold(s)
  },

  get holding(): boolean {
    return engine?.holding ?? false
  },

  relocate(s: number): void {
    engine?.relocate(s, nowSec())
    lastSample = null
  },

  /**
   * Whether the frame at `nowMs` should render. The puck and the camera both
   * ask, so on calm stretches they drop the same frames and never drift apart.
   */
  frameDue(nowMs: number): boolean {
    if (document.visibilityState === 'hidden') return false
    if (frameDecision.at === nowMs) return frameDecision.due
    const due = nowMs - lastFrameMs >= Math.max(frameIntervalMs, frameFloorMs) - 2
    if (due) lastFrameMs = nowMs
    frameDecision = { at: nowMs, due }
    return due
  },

  /** Ms from `nowMs` until the next frame is due, for a tick that can sleep until then. */
  untilFrame(nowMs: number): number {
    if (document.visibilityState === 'hidden') return HIDDEN_RECHECK_MS
    return Math.max(0, lastFrameMs + Math.max(frameIntervalMs, frameFloorMs) - 2 - nowMs)
  },

  /** 0 renders every frame; ~33 halves the rate to 30 fps, and longer spaces frames out for slow scenes. */
  setFrameInterval(ms: number): void {
    frameIntervalMs = ms
  },

  /** The shortest frame interval allowed whatever the camera asks for, as under battery saver. */
  setFrameFloor(ms: number): void {
    frameFloorMs = ms
  },

  fixInterval: readonly(fixInterval),

  setFixInterval(ms: number): void {
    if (ms === fixInterval.value) return
    fixInterval.value = ms
    engine?.setFixInterval(ms)
    source?.setFixInterval(ms)
  },

  /** Consumers in the same frame share one sample, so they never disagree. */
  sample(t = nowSec()): PuckState | null {
    if (!engine) return null
    if (lastSample && Math.abs(t - lastSample.t) < FRAME_SEC) return lastSample.puck
    const puck = engine.sample(t)
    lastSample = { t, puck }
    return puck
  },

  get route(): NavRoute | null {
    return engine?.navRoute ?? null
  },

  stepsBetween(from: number, to: number): number {
    return engine?.stepsBetween(from, to) ?? 0
  },

  get diagnostics() {
    return engine?.diagnostics ?? null
  },
}
