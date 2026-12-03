/**
 * Parse and validate a federation handle (alias@domain)
 * @param handle - Full handle string
 * @returns Parsed handle parts or null if invalid
 */
export function parseHandle(handle: string): { alias: string; domain: string } | null {
  const parts = handle.split('@')
  if (parts.length !== 2) return null
  
  const [alias, domain] = parts
  
  // Validate alias: alphanumeric, underscores, 3-30 chars
  if (!/^[a-zA-Z0-9_]{3,30}$/.test(alias)) return null
  
  // Validate domain: basic domain format check (allows optional port number)
  // Matches: localhost, example.com, localhost:5000, 192.168.1.1:3000
  if (!/^[a-zA-Z0-9][a-zA-Z0-9.-]*[a-zA-Z0-9](:\d+)?$/.test(domain)) return null
  
  return { alias, domain }
}

/**
 * Validate a handle alias format
 * @param alias - Alias to validate
 * @returns true if valid
 */
export function isValidAlias(alias: string): boolean {
  return /^[a-zA-Z0-9_]{3,30}$/.test(alias)
}
