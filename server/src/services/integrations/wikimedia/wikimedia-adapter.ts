import type { PlacePhoto } from '../../../types/place.types'
import { SOURCE } from '../../../constants/sources'

/**
 * Interface for Wikimedia Commons image data
 */
export interface WikimediaImageInfo {
  url: string
  thumburl?: string
  width: number
  height: number
  size: number
  mime: string
  extmetadata?: {
    DateTime?: { value: string }
    Artist?: { value: string }
    License?: { value: string }
    LicenseShortName?: { value: string }
    UsageTerms?: { value: string }
    AttributionRequired?: { value: string }
    Restrictions?: { value: string }
    ImageDescription?: { value: string }
    Categories?: { value: string }
  }
}

export interface WikimediaPageData {
  pageid: number
  title: string
  imageinfo: WikimediaImageInfo[]
}

/**
 * Adapter for transforming Wikimedia Commons API data to unified formats
 */
export class WikimediaAdapter {
  /**
   * Adapt Wikimedia Commons image data to PlacePhoto format
   */
  adaptImageData(page: WikimediaPageData, imageInfo: WikimediaImageInfo): PlacePhoto {
    const fileName = page.title.replace(/^File:/, '')
    
    return {
      url: imageInfo.thumburl || imageInfo.url,
      sourceId: SOURCE.WIKIMEDIA,
      width: imageInfo.width,
      height: imageInfo.height,
      alt: this.extractImageDescription(imageInfo) || fileName,
      isPrimary: false, // Will be set by the calling code if needed
      metadata: this.extractImageMetadata(imageInfo),
    }
  }

  /**
   * Extract image description from metadata
   */
  private extractImageDescription(imageInfo: WikimediaImageInfo): string | null {
    if (!imageInfo.extmetadata) return null

    const description = imageInfo.extmetadata.ImageDescription?.value
    if (!description) return null

    // Clean up HTML and wiki markup from description
    return description
      .replace(/<[^>]+>/g, '') // Remove HTML tags
      .replace(/\[\[([^|\]]+)\|?[^\]]*\]\]/g, '$1') // Convert wiki links to plain text
      .replace(/\{\{[^}]+\}\}/g, '') // Remove templates
      .trim()
  }

  /**
   * Extract useful metadata from image info
   */
  private extractImageMetadata(imageInfo: WikimediaImageInfo): Record<string, string> {
    const metadata: Record<string, string> = {}

    if (!imageInfo.extmetadata) return metadata

    const extMeta = imageInfo.extmetadata

    // Extract license information
    if (extMeta.License?.value) {
      metadata.license = extMeta.License.value
    }
    if (extMeta.LicenseShortName?.value) {
      metadata.licenseShort = extMeta.LicenseShortName.value
    }
    if (extMeta.UsageTerms?.value) {
      metadata.usageTerms = extMeta.UsageTerms.value
    }

    // Extract attribution information
    if (extMeta.Artist?.value) {
      metadata.artist = this.cleanHtmlFromMetadata(extMeta.Artist.value)
    }
    if (extMeta.AttributionRequired?.value) {
      metadata.attributionRequired = extMeta.AttributionRequired.value
    }

    // Extract date
    if (extMeta.DateTime?.value) {
      metadata.dateTime = extMeta.DateTime.value
    }

    // Extract restrictions
    if (extMeta.Restrictions?.value) {
      metadata.restrictions = extMeta.Restrictions.value
    }

    // Extract categories
    if (extMeta.Categories?.value) {
      metadata.categories = extMeta.Categories.value
    }

    return metadata
  }

  /**
   * Clean HTML and wiki markup from metadata values
   */
  private cleanHtmlFromMetadata(value: string): string {
    return value
      .replace(/<[^>]+>/g, '') // Remove HTML tags
      .replace(/\[\[([^|\]]+)\|?[^\]]*\]\]/g, '$1') // Convert wiki links to plain text
      .replace(/\{\{[^}]+\}\}/g, '') // Remove templates
      .replace(/&lt;/g, '<')
      .replace(/&gt;/g, '>')
      .replace(/&amp;/g, '&')
      .replace(/&quot;/g, '"')
      .trim()
  }
}
