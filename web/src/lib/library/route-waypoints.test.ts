import { describe, expect, test } from 'vitest'
import type { RouteWaypoint } from '@/types/routes.types'
import {
  insertWaypoint,
  isClosedLoop,
  outAndBack,
  removeWaypoint,
  reverseWaypoints,
  startLoopAt,
} from './route-waypoints'

const A: RouteWaypoint = { lat: 0, lng: 0 }
const B: RouteWaypoint = { lat: 0, lng: 1 }
const C: RouteWaypoint = { lat: 1, lng: 1 }
const D: RouteWaypoint = { lat: 1, lng: 0 }
const straight = (w: RouteWaypoint): RouteWaypoint => ({ ...w, pathMode: 'straight' })

/** Each leg as "from>to" with a `~` when drawn straight. */
const legs = (w: RouteWaypoint[]) =>
  w.slice(1).map((p, i) => `${key(w[i])}>${key(p)}${p.pathMode === 'straight' ? '~' : ''}`)
const key = (p: RouteWaypoint) => ['A', 'B', 'C', 'D'][[A, B, C, D].findIndex(q => q.lat === p.lat && q.lng === p.lng)]

describe('insertWaypoint', () => {
  test('splits a straight leg into two straight legs', () => {
    const out = insertWaypoint([A, straight(C)], 1, B)
    expect(legs(out)).toEqual(['A>B~', 'B>C~'])
  })

  test('appends and prepends without inventing a mode', () => {
    expect(legs(insertWaypoint([A, straight(B)], 2, C))).toEqual(['A>B~', 'B>C'])
    expect(insertWaypoint([straight(B)], 0, A)[1].pathMode).toBeUndefined()
  })
})

describe('removeWaypoint', () => {
  test('merged leg keeps the mode of the leg into the next point', () => {
    expect(legs(removeWaypoint([A, B, straight(C)], 1))).toEqual(['A>C~'])
    expect(legs(removeWaypoint([A, straight(B), C], 1))).toEqual(['A>C'])
  })

  test('removing the start clears the new start’s leg', () => {
    expect(removeWaypoint([A, straight(B), C], 0)[0].pathMode).toBeUndefined()
  })

  test('removing a loop’s start keeps it closed at the next point', () => {
    const out = removeWaypoint([A, B, C, straight(A)], 0)
    expect(isClosedLoop(out)).toBe(true)
    expect(legs(out)).toEqual(['B>C', 'C>B~'])
  })
})

describe('reverseWaypoints', () => {
  test('a leg arrives at what used to be its start', () => {
    expect(legs(reverseWaypoints([A, straight(B), C]))).toEqual(['C>B', 'B>A~'])
  })
})

describe('outAndBack', () => {
  test('each return leg mirrors its outbound leg', () => {
    expect(legs(outAndBack([A, straight(B), C]))).toEqual(['A>B~', 'B>C', 'C>B', 'B>A~'])
  })
})

describe('startLoopAt', () => {
  test('rotates a loop and keeps every leg’s mode', () => {
    const loop = [A, straight(B), C, D, straight(A)]
    const out = startLoopAt(loop, 2)
    expect(legs(out)).toEqual(['C>D', 'D>A~', 'A>B~', 'B>C'])
    expect(isClosedLoop(out)).toBe(true)
  })

  test('leaves an open route alone', () => {
    expect(startLoopAt([A, B, C], 1)).toEqual([A, B, C])
  })
})
