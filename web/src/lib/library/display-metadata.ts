import type { IconPack } from '@/types/icon.types'

export interface DisplayMetadata {
  name?: string
  description?: string
  icon?: string
  iconPack?: IconPack
  iconColor?: string
}

/** Copy the decrypted display fields that are present onto a library row. */
export function stampMetadata<T extends { [K in keyof DisplayMetadata]?: DisplayMetadata[K] | null }>(
  target: T,
  metadata: DisplayMetadata,
): void {
  if (metadata.name !== undefined) target.name = metadata.name
  if (metadata.description !== undefined) target.description = metadata.description
  if (metadata.icon !== undefined) target.icon = metadata.icon
  if (metadata.iconPack !== undefined) target.iconPack = metadata.iconPack
  if (metadata.iconColor !== undefined) target.iconColor = metadata.iconColor
}
