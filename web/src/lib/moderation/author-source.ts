/** The service an author key's namespace names, for the second line of a blocked row. */
export function authorSource(authorKey: string): string {
  const namespace = authorKey.slice(0, authorKey.indexOf(':'))
  const known: Record<string, string> = { parchment: 'Parchment', osm: 'OpenStreetMap', mangrove: 'Mangrove' }
  return known[namespace] ?? namespace.charAt(0).toUpperCase() + namespace.slice(1)
}
