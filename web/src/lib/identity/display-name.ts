import { handleAlias } from './handle'

export function fullName(user: { firstName?: string | null; lastName?: string | null }): string {
  return [user.firstName, user.lastName].filter(Boolean).join(' ')
}

/** The friend's own name, or the alias part of their handle when they have none. */
export function friendDisplayName(friend: { friendName?: string | null; friendHandle: string }): string {
  return friend.friendName || handleAlias(friend.friendHandle)
}

/** Two letters to stand in for a missing avatar: the first of each of two words, or the first two. */
export function nameInitials(name: string): string {
  const trimmed = name.trim()
  if (!trimmed) return '?'
  const words = trimmed.split(/\s+/)
  if (words.length >= 2) return (words[0][0] + words[1][0]).toUpperCase()
  return trimmed.slice(0, 2).toUpperCase()
}
