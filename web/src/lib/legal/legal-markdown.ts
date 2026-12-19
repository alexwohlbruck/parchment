/**
 * The subset of Markdown the legal pages are written in, parsed to blocks a
 * template renders, so no HTML string reaches the page.
 */
export type Inline =
  | { type: 'text'; text: string }
  | { type: 'strong'; text: string }
  | { type: 'code'; text: string }
  | { type: 'link'; text: string; href: string }

export type Block =
  | { type: 'heading'; level: 1 | 2 | 3; id: string; content: Inline[] }
  | { type: 'paragraph'; content: Inline[] }
  | { type: 'list'; items: Inline[][] }
  | { type: 'table'; head: Inline[][]; rows: Inline[][][] }

const INLINE = /\*\*(.+?)\*\*|`([^`]+)`|\[([^\]]+)\]\(([^)\s]+)\)/g

export function parseInline(source: string): Inline[] {
  const parts: Inline[] = []
  let last = 0
  for (const match of source.matchAll(INLINE)) {
    if (match.index > last) parts.push({ type: 'text', text: source.slice(last, match.index) })
    if (match[1] !== undefined) parts.push({ type: 'strong', text: match[1] })
    else if (match[2] !== undefined) parts.push({ type: 'code', text: match[2] })
    else parts.push({ type: 'link', text: match[3], href: match[4] })
    last = match.index + match[0].length
  }
  if (last < source.length) parts.push({ type: 'text', text: source.slice(last) })
  return parts
}

export function slugify(text: string): string {
  return text.toLowerCase().replace(/[^a-z0-9]+/g, '-').replace(/^-|-$/g, '')
}

const cells = (row: string) => row.trim().replace(/^\||\|$/g, '').split('|').map((cell) => parseInline(cell.trim()))

export function parseLegalMarkdown(source: string): Block[] {
  const blocks: Block[] = []
  const lines = source.split('\n')
  let i = 0
  while (i < lines.length) {
    const line = lines[i]
    const heading = /^(#{1,3}) (.+)$/.exec(line)
    if (!line.trim()) {
      i++
    } else if (heading) {
      const text = heading[2].trim()
      blocks.push({ type: 'heading', level: heading[1].length as 1 | 2 | 3, id: slugify(text), content: parseInline(text) })
      i++
    } else if (line.startsWith('- ')) {
      const items: string[] = []
      for (; i < lines.length && (lines[i].startsWith('- ') || /^\s+\S/.test(lines[i])); i++) {
        if (lines[i].startsWith('- ')) items.push(lines[i].slice(2))
        else items[items.length - 1] += ` ${lines[i].trim()}`
      }
      blocks.push({ type: 'list', items: items.map(parseInline) })
    } else if (line.startsWith('|')) {
      const rows: string[] = []
      for (; i < lines.length && lines[i].startsWith('|'); i++) rows.push(lines[i])
      const body = rows.slice(1).filter((row) => !/^\|[\s|:-]+\|$/.test(row.trim()))
      blocks.push({ type: 'table', head: cells(rows[0]), rows: body.map(cells) })
    } else {
      const text: string[] = []
      for (; i < lines.length && lines[i].trim() && !/^(#{1,3} |- |\|)/.test(lines[i]); i++) text.push(lines[i].trim())
      blocks.push({ type: 'paragraph', content: parseInline(text.join(' ')) })
    }
  }
  return blocks
}
