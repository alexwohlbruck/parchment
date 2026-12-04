import { describe, test, expect } from 'bun:test'
import { escapeXml, tagsXml } from './osm-xml'

describe('escapeXml', () => {
  test('escapes the five XML special characters', () => {
    expect(escapeXml(`a & b < c > "d" 'e'`)).toBe('a &amp; b &lt; c &gt; &quot;d&quot; &apos;e&apos;')
  })
})

describe('tagsXml', () => {
  test('trims and escapes tags, dropping blank keys and values', () => {
    expect(tagsXml({ ' name ': ' Tom & Co ', empty: '  ', '': 'x' })).toBe('<tag k="name" v="Tom &amp; Co"/>')
  })

  test('is empty for no tags', () => {
    expect(tagsXml({})).toBe('')
  })
})
