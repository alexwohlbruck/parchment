import { describe, expect, it } from 'vitest'
import { parseInline, parseLegalMarkdown } from './legal-markdown'
import privacy from '../../../../docs/native/store/privacy-policy.md?raw'
import terms from '../../../../docs/native/store/terms-of-service.md?raw'

describe('parseInline', () => {
  it('reads bold, code and links between plain text', () => {
    expect(parseInline('See **this** at `a.b` or [docs](https://x.test).')).toEqual([
      { type: 'text', text: 'See ' },
      { type: 'strong', text: 'this' },
      { type: 'text', text: ' at ' },
      { type: 'code', text: 'a.b' },
      { type: 'text', text: ' or ' },
      { type: 'link', text: 'docs', href: 'https://x.test' },
      { type: 'text', text: '.' },
    ])
  })
})

describe('parseLegalMarkdown', () => {
  it('joins wrapped paragraphs and list items, and anchors headings', () => {
    const blocks = parseLegalMarkdown('## Who we are\n\nOne\ntwo.\n\n- first\n  continued\n- second\n')
    expect(blocks).toEqual([
      { type: 'heading', level: 2, id: 'who-we-are', content: [{ type: 'text', text: 'Who we are' }] },
      { type: 'paragraph', content: [{ type: 'text', text: 'One two.' }] },
      {
        type: 'list',
        items: [[{ type: 'text', text: 'first continued' }], [{ type: 'text', text: 'second' }]],
      },
    ])
  })

  it('reads a table without its divider row', () => {
    const [table] = parseLegalMarkdown('| Data | Kept |\n|---|---|\n| Logs | 30 days |\n')
    expect(table).toEqual({
      type: 'table',
      head: [[{ type: 'text', text: 'Data' }], [{ type: 'text', text: 'Kept' }]],
      rows: [[[{ type: 'text', text: 'Logs' }], [{ type: 'text', text: '30 days' }]]],
    })
  })

  it('parses both drafts with every in-page link pointing at a heading', () => {
    for (const doc of [privacy, terms]) {
      const blocks = parseLegalMarkdown(doc)
      const ids = new Set(blocks.flatMap((b) => (b.type === 'heading' ? [b.id] : [])))
      const anchors = JSON.stringify(blocks).match(/"href":"#[^"]+"/g) ?? []
      for (const anchor of anchors) expect(ids).toContain(anchor.slice(9, -1))
      expect(blocks[0]).toMatchObject({ type: 'heading', level: 1 })
    }
  })
})
