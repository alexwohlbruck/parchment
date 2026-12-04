import { isAlert, type Announcement } from './announcements'
import type { SoundMode } from './guidance-preferences'
import { navigationSpeechRate, speechDuration } from './speech-rate'

/** Below this speed, m/s, there is no telling how long the traveller has before the next maneuver. */
const MOVING_SPEED = 0.5
const MIN_PLAYBACK_MS = 8000
const MAX_PLAYBACK_MS = 30_000
const PLAYBACK_MARGIN_SEC = 3
const MIN_AGE_MS = 500

export function isSpoken(sound: SoundMode, announcement: Announcement): boolean {
  if (sound === 'silent') return false
  return sound !== 'alerts' || isAlert(announcement)
}

/** Urgent speech interrupts what is playing and is felt as well as heard. */
export function isUrgent(announcement: Announcement): boolean {
  return (
    (announcement.kind === 'hazard' && announcement.hazard.severity === 'high') ||
    (announcement.kind === 'maneuver' && announcement.phase === 'now')
  )
}

/**
 * Seconds the announcement has before the maneuver it must not talk over: its own
 * turn for an early prompt, otherwise the next step ahead. Undefined when unknown.
 */
export function speechWindow(
  announcement: Announcement,
  steps: { startDistance: number }[],
  s: number,
  speed: number,
  adaptive: boolean,
): number | undefined {
  const maneuver = announcement.kind === 'maneuver' ? announcement : null
  const after = maneuver ? maneuver.step.startDistance : s
  const deadline =
    maneuver && maneuver.phase !== 'now'
      ? maneuver.step.startDistance
      : steps.find(step => step.startDistance > after + 1)?.startDistance
  return adaptive && deadline !== undefined && speed > MOVING_SPEED ? (deadline - s) / speed : undefined
}

/** The rate to speak `text` at, and how stale it may get in the queue before it is dropped. */
export function speechDelivery(text: string, baseRate: number, availableSeconds?: number): { rate: number; maxAgeMs: number } {
  const rate = navigationSpeechRate(text, baseRate, availableSeconds)
  const playbackBudget = Math.min(MAX_PLAYBACK_MS, Math.max(MIN_PLAYBACK_MS, (speechDuration(text, rate) + PLAYBACK_MARGIN_SEC) * 1000))
  const maxAgeMs = availableSeconds ? Math.max(MIN_AGE_MS, Math.min(playbackBudget, availableSeconds * 1000)) : playbackBudget
  return { rate, maxAgeMs }
}
