export function escapeXml(str: string): string {
  return str
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&apos;')
}

export function tagsXml(tags: Record<string, string>): string {
  return Object.entries(tags)
    .filter(([k, v]) => k.trim() && v.trim())
    .map(([k, v]) => `<tag k="${escapeXml(k.trim())}" v="${escapeXml(v.trim())}"/>`)
    .join('')
}
