import { describe, expect, it } from 'vitest'
import { keepOfflineRows, replaceOfflineRow } from './offline-rows'

const row = (id: string, name = id) => ({ id, name })

describe('keepOfflineRows', () => {
  it('keeps rows created offline ahead of the server list', () => {
    expect(keepOfflineRows([row('offline-1'), row('a')], [row('a'), row('b')]).map(r => r.id)).toEqual(['offline-1', 'a', 'b'])
  })

  it('drops server rows the new list no longer has', () => {
    expect(keepOfflineRows([row('gone')], [row('a')]).map(r => r.id)).toEqual(['a'])
  })
})

describe('replaceOfflineRow', () => {
  it('puts the server row where the offline one was', () => {
    expect(replaceOfflineRow([row('a'), row('offline-1'), row('b')], 'offline-1', row('s1')).map(r => r.id)).toEqual(['a', 's1', 'b'])
  })

  it('drops the copy a replayed create already added', () => {
    expect(replaceOfflineRow([row('s1', 'early'), row('offline-1')], 'offline-1', row('s1', 'final'))).toEqual([row('s1', 'final')])
  })

  it('adds the row in front when the offline one is gone', () => {
    expect(replaceOfflineRow([row('a')], 'offline-1', row('s1')).map(r => r.id)).toEqual(['s1', 'a'])
  })
})
