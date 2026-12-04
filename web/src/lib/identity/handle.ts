export function handleDomain(handle: string): string {
  const at = handle.lastIndexOf('@')
  return at === -1 ? '' : handle.slice(at + 1).toLowerCase()
}

/** True when `handle` lives on a different server than `ourDomain`. */
export function isRemoteHandle(handle: string, ourDomain: string): boolean {
  const domain = handleDomain(handle)
  if (!domain || !ourDomain) return false
  return domain !== ourDomain.toLowerCase()
}

/** The part of a handle before the `@`. */
export function handleAlias(handle: string): string {
  return handle.split('@')[0]
}

/** Two letters to stand in for a missing avatar. */
export function handleInitials(handle: string): string {
  return handleAlias(handle).slice(0, 2).toUpperCase()
}
