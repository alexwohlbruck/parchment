import { computed } from 'vue'
import { useI18n } from 'vue-i18n'
import { useAuthService } from '@/services/auth/auth.service'
import { useSubscriptionService } from '@/services/subscription/subscription.service'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { useAskStore } from '@/stores/ask.store'
import { useAskService } from '@/services/ask/ask.service'
import { isAskConfigured } from '@/lib/ask/ask-access'
import { fuzzyFilter } from '@/lib/fuzzy-filter'
import {
  settingsIndex,
  type SettingsPageDef,
  type SettingsSectionDef,
} from '@/lib/settings/settings-index'

// A flat search target: one entry per section AND per item, so a user can
// type "3D terrain" and land on the right place. Items inherit their
// section's anchor since items aren't anchored individually in the DOM.
export type SettingsSearchEntry = {
  pageId: string
  to: string
  pageTitle: string
  sectionId: string
  sectionTitle: string
  hash: string
  // The text the user is actually looking for: section title for section
  // entries, item title for item entries.
  title: string
  description?: string
  subtitle: string
  // Concatenated, lowercased haystack for fuzzy matching. Includes title,
  // description, page title, and any extra keywords from the index.
  haystack: string
  query?: Record<string, string>
}

export function useSettingsIndex() {
  const { t, te } = useI18n()
  const authService = useAuthService()
  const subscriptionService = useSubscriptionService()
  const integrationStore = useIntegrationsStore()
  const askStore = useAskStore()
  useAskService().loadAccess().catch(() => null)

  const tr = (key: string | undefined): string | undefined => {
    if (!key) return undefined
    return te(key) ? t(key) : undefined
  }

  // Filter out pages the current user can't access. Permissions on a page
  // hide all of its sections from both the sub-nav and the search.
  const allowedPages = computed<SettingsPageDef[]>(() => {
    return settingsIndex.filter(page => {
      if (page.pageId === 'ask' && !isAskConfigured(askStore.access)) return false
      return !page.permissions || authService.hasPermission(page.permissions)
    })
  })

  // Admin pages sit under their own heading. A user without any sees one
  // unlabelled list, since "personal" means nothing without the contrast.
  const pageGroups = computed<{ titleKey?: string; pages: SettingsPageDef[] }[]>(() => {
    const personal = allowedPages.value.filter(page => !page.admin)
    const admin = allowedPages.value.filter(page => page.admin)
    if (admin.length === 0) return [{ pages: personal }]
    return [
      { titleKey: 'settings.groups.personal', pages: personal },
      { titleKey: 'settings.groups.admin', pages: admin },
    ]
  })

  // The subscription section (nested under the account page) is hidden when
  // billing is disabled — self-hosted or not configured — so search and the
  // sub-nav don't surface a section that renders nothing.
  const isSectionVisible = (section: SettingsSectionDef): boolean => {
    if (section.id === 'subscription') {
      return subscriptionService.billingEnabled.value
    }
    return true
  }

  // Sections grouped by page, with i18n applied. Used by the sidebar to
  // render sub-nav items beneath each tab.
  const sectionsByPage = computed(() => {
    const map = new Map<
      string,
      { id: string; title: string; hash: string; to?: string }[]
    >()
    for (const page of allowedPages.value) {
      map.set(
        page.pageId,
        page.sections.filter(isSectionVisible).map(section => ({
          id: section.id,
          title: tr(section.titleKey) ?? section.id,
          hash: `#${section.id}`,
          to: section.to,
        })),
      )
    }
    return map
  })

  // Flat search index. Sections come first; items follow grouped under
  // their section, which keeps fuzzysort's score ordering meaningful.
  const searchEntries = computed<SettingsSearchEntry[]>(() => {
    const entries: SettingsSearchEntry[] = []
    for (const page of allowedPages.value) {
      const pageTitle = tr(`settings.${page.pageId}.title`) ?? page.pageId
      for (const section of page.sections) {
        if (!isSectionVisible(section)) continue
        const sectionTitle = tr(section.titleKey) ?? section.id
        const sectionDescription = tr(section.descriptionKey)
        entries.push({
          pageId: page.pageId,
          to: section.to ?? page.to,
          pageTitle,
          sectionId: section.id,
          sectionTitle,
          hash: `#${section.id}`,
          title: sectionTitle,
          description: sectionDescription,
          subtitle: pageTitle,
          haystack: buildHaystack(
            sectionTitle,
            sectionDescription,
            pageTitle,
            section.keywords,
          ),
        })

        for (const item of section.items ?? []) {
          const itemTitle = tr(item.titleKey) ?? item.titleKey
          const itemDescription = tr(item.descriptionKey)
          entries.push({
            pageId: page.pageId,
            to: page.to,
            pageTitle,
            sectionId: section.id,
            sectionTitle,
            hash: `#${section.id}`,
            title: itemTitle,
            description: itemDescription,
            subtitle: joinDistinct(pageTitle, sectionTitle),
            haystack: buildHaystack(
              itemTitle,
              itemDescription,
              `${pageTitle} ${sectionTitle}`,
              item.keywords,
            ),
          })
        }
      }
      entries.push(...integrationEntries(page, pageTitle))
    }
    return entries
  })

  // Each integration on an integrations page is its own result, opening
  // the catalog filtered to that tile.
  function integrationEntries(
    page: SettingsPageDef,
    pageTitle: string,
  ): SettingsSearchEntry[] {
    const section = page.sections[0]
    if (!page.integrationScope || !section) return []
    const sectionTitle = tr(section.titleKey) ?? section.id
    const definitions = new Map(
      integrationStore.allIntegrations
        .filter(({ scope }) => scope === page.integrationScope)
        .map(({ integration }) => [integration.id, integration]),
    )
    return [...definitions.values()].map(integration => ({
      pageId: page.pageId,
      to: page.to,
      pageTitle,
      sectionId: section.id,
      sectionTitle,
      hash: `#${section.id}`,
      title: integration.name,
      description: integration.description || undefined,
      subtitle: joinDistinct(pageTitle, sectionTitle),
      haystack: buildHaystack(
        integration.name,
        integration.description,
        pageTitle,
        integration.capabilities.map(id =>
          t(`settings.integrations.capabilities.${id}`),
        ),
      ),
      query: { integration: integration.id },
    }))
  }

  function search(query: string, limit = 12): SettingsSearchEntry[] {
    const trimmed = query.trim()
    if (!trimmed) return []
    const matches = fuzzyFilter(searchEntries.value, trimmed, {
      keys: ['haystack'],
      threshold: -10000,
    })
    return matches.slice(0, limit)
  }

  return {
    allowedPages,
    pageGroups,
    sectionsByPage,
    searchEntries,
    search,
  }
}

function buildHaystack(
  title: string,
  description: string | undefined,
  context: string,
  keywords: string[] | undefined,
): string {
  return [title, description ?? '', context, ...(keywords ?? [])]
    .filter(Boolean)
    .join(' ')
    .toLowerCase()
}

function joinDistinct(pageTitle: string, sectionTitle: string): string {
  return pageTitle === sectionTitle
    ? pageTitle
    : `${pageTitle} · ${sectionTitle}`
}
