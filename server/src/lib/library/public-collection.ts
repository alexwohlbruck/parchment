import type {
  Bookmark,
  Collection,
  PublicBookmark,
  PublicCollection,
} from '../../types/library.types'

export function toPublicCollection(collection: Collection): PublicCollection {
  return {
    id: collection.id,
    scheme: collection.scheme,
    name: collection.name,
    description: collection.description,
    icon: collection.icon,
    iconPack: collection.iconPack,
    iconColor: collection.iconColor,
    publicRole: collection.publicRole,
    createdAt: collection.createdAt,
    updatedAt: collection.updatedAt,
  }
}

export function toPublicBookmark(bookmark: Bookmark): PublicBookmark {
  return {
    id: bookmark.id,
    externalIds: bookmark.externalIds,
    name: bookmark.name,
    address: bookmark.address,
    lat: bookmark.lat,
    lng: bookmark.lng,
    icon: bookmark.icon,
    iconPack: bookmark.iconPack,
    iconColor: bookmark.iconColor,
    createdAt: bookmark.createdAt,
    updatedAt: bookmark.updatedAt,
  }
}
