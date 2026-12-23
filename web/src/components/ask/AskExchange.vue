<script setup lang="ts">
import { useI18n } from 'vue-i18n'
import { PlaceCard } from '@/components/place/card'
import { ITEM_ROW_SURFACES } from '@/components/ui/item-row'
import { EmptyState } from '@/components/ui/empty-state'
import { ArrowRightIcon, CornerUpRightIcon, GlobeIcon, MapIcon, MapPinOffIcon } from 'lucide-vue-next'
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import { Button } from '@/components/ui/button'
import { createSearchResultsRoute } from '@/lib/search/search-result'
import { intentFilters } from '@/lib/search/query-intent'
import AskTrace from './AskTrace.vue'
import AskAnswer from './AskAnswer.vue'
import AskFollowUps from './AskFollowUps.vue'
import AskSources from './AskSources.vue'
import AskTripCard from './AskTripCard.vue'
import AskRouteCard from './AskRouteCard.vue'
import AskReviewQuotes from './AskReviewQuotes.vue'
import ContentActions from '@/components/moderation/ContentActions.vue'
import { askAnswerTarget } from '@/lib/moderation/report-target'
import DirectionsLoading from '@/components/directions/DirectionsLoading.vue'
import { AppRoute } from '@/router/app-route'
import type { AskExchange, AskSkill } from '@/types/ask.types'
import type { Place } from '@/types/place.types'
import { isPlaced } from '@/lib/place/place-draft'

const props = defineProps<{
  exchange: AskExchange
  /** Only the latest exchange offers follow-ups. */
  latest?: boolean
}>()

/** Only an answer arriving now reveals itself; one reopened or scrolled back to is already read. */
const live = props.exchange.status === 'running'

const emit = defineEmits<{
  retry: []
  'place-hover': [placeId: string]
  'place-leave': []
  'place-open': [place: Place]
  'follow-up': [question: string]
}>()

const { t } = useI18n()
const router = useRouter()

const SKILLS = {
  'find-on-web': { icon: GlobeIcon, label: 'ask.skills.findOnWeb' },
} satisfies Record<AskSkill, { icon: unknown; label: string }>

const skill = computed(() => (props.exchange.skill ? SKILLS[props.exchange.skill] : null))

/** What a lookup has read so far, shown until the answer cites the places themselves. */
const drafts = computed(() =>
  props.exchange.places.length ? [] : (Object.values(props.exchange.drafts ?? {}) as Place[]),
)

const browseRoute = computed(() => {
  const intent = props.exchange.browse
  if (!intent?.category) return null
  return createSearchResultsRoute({
    categoryId: intent.category.id,
    categoryName: intent.category.name,
    filters: intentFilters(intent),
  })
})
</script>

<template>
  <section class="flex flex-col gap-3">
    <div class="flex flex-col gap-1">
      <span v-if="skill" class="flex items-center gap-1.5 text-sm text-muted-foreground">
        <component :is="skill.icon" class="size-3.5" />
        {{ t(skill.label) }}
      </span>
      <h2 class="text-lg font-bold text-foreground tracking-tight leading-tight">
        {{ exchange.question }}
      </h2>
    </div>

    <AskTrace
      :steps="exchange.steps"
      :running="exchange.status === 'running'"
      :started-at="exchange.startedAt"
      :finished-at="exchange.finishedAt"
    />

    <EmptyState
      v-if="exchange.status === 'error'"
      tone="error"
      :title="t('ask.error')"
      :description="exchange.error"
    >
      <Button size="sm" variant="outline" @click="emit('retry')">{{ t('ask.retry') }}</Button>
    </EmptyState>

    <AskAnswer
      v-if="exchange.text"
      :text="exchange.text"
      :places="exchange.places"
      :animate="live"
      @place-open="emit('place-open', $event)"
      @place-hover="emit('place-hover', $event)"
      @place-leave="emit('place-leave')"
    />
    <ContentActions
      v-if="exchange.status === 'done' && exchange.text"
      class="self-end -mt-2"
      :target="askAnswerTarget(`ask-${exchange.startedAt}`, exchange.text, exchange.question)"
      :report-label="t('moderation.reportAnswer')"
    />

    <template v-if="exchange.trip">
      <AskTripCard v-if="exchange.plan" :plan="exchange.plan" :stops="exchange.trip.stops" />
      <div v-else-if="exchange.plan === undefined" :class="ITEM_ROW_SURFACES.row" class="py-6">
        <DirectionsLoading />
      </div>
      <Button v-else class="self-start" @click="router.push({ name: AppRoute.DIRECTIONS })">
        <CornerUpRightIcon class="size-4" />
        {{ exchange.trip.to.name ? t('ask.trip.directionsTo', { name: exchange.trip.to.name }) : t('ask.trip.directions') }}
      </Button>
    </template>

    <AskRouteCard v-if="exchange.route" :id="exchange.route.id" />

    <div v-if="exchange.canvas" :class="ITEM_ROW_SURFACES.row" class="flex items-center gap-3 px-3 py-2.5">
      <span class="flex size-8 shrink-0 items-center justify-center rounded-full bg-muted">
        <MapIcon class="size-4 text-muted-foreground" />
      </span>
      <span class="min-w-0 flex-1">
        <span class="block truncate text-sm font-medium">{{ exchange.canvas.name }}</span>
        <span class="block text-xs text-muted-foreground">{{ t('ask.canvas.saved') }}</span>
      </span>
      <Button size="sm" @click="router.push({ name: AppRoute.CANVAS_EDITOR, params: { id: exchange.canvas.id } })">
        {{ t('ask.canvas.open') }}
      </Button>
    </div>

    <EmptyState
      v-if="exchange.status === 'done' && !exchange.places.length && !exchange.text && !exchange.trip && !exchange.canvas && !exchange.route"
      :icon="MapPinOffIcon"
      :title="t('ask.empty.title')"
      :description="t('ask.empty.description')"
      variant="inline"
    />

    <ol v-if="exchange.places.length" class="flex flex-col gap-2">
      <li
        v-for="{ place, reason, reviews } in exchange.places"
        :key="place.id"
        :class="ITEM_ROW_SURFACES.row"
        @mouseenter="emit('place-hover', place.id)"
        @mouseleave="emit('place-leave')"
      >
        <PlaceCard :place="place as Place" variant="plain" size="sm" density="rich" :navigate="isPlaced(place)" />
        <p v-if="reason" class="px-3 text-sm text-foreground" :class="reviews?.length ? 'pb-1.5' : 'pb-2.5'">
          {{ reason }}
        </p>
        <AskReviewQuotes v-if="reviews?.length" :place="place as Place" :reviews="reviews" />
      </li>
    </ol>

    <ol v-if="drafts.length" class="flex flex-col gap-2">
      <li
        v-for="place in drafts"
        :key="place.id"
        :class="ITEM_ROW_SURFACES.row"
        @mouseenter="emit('place-hover', place.id)"
        @mouseleave="emit('place-leave')"
      >
        <PlaceCard :place="place" variant="plain" size="sm" density="rich" :navigate="false" />
      </li>
    </ol>

    <Button
      v-if="exchange.status === 'done' && browseRoute"
      variant="ghost"
      size="sm"
      class="self-start -ml-2 text-muted-foreground"
      @click="router.push(browseRoute)"
    >
      {{ t('ask.seeAll', { name: exchange.browse!.category!.name }) }}
      <ArrowRightIcon class="size-4" />
    </Button>

    <AskSources v-if="exchange.sources?.length" :sources="exchange.sources" />

    <AskFollowUps
      v-if="latest && exchange.status === 'done' && exchange.followUps?.length"
      :questions="exchange.followUps"
      @ask="emit('follow-up', $event)"
    />
  </section>
</template>
