<script setup lang="ts">
import { ref, computed } from 'vue'
import { useI18n } from 'vue-i18n'
import DetailPanelLayout from '@/components/sheet/layouts/DetailPanelLayout.vue'
import SheetFooter from '@/components/sheet/SheetFooter.vue'
import { Button } from '@/components/ui/button'
import { Badge } from '@/components/ui/badge'
import { Textarea } from '@/components/ui/textarea'
import { Skeleton } from '@/components/ui/skeleton'
import {
  MessageSquareIcon,
  ExternalLinkIcon,
  CheckCircleIcon,
  RotateCcwIcon,
  SendIcon,
} from 'lucide-vue-next'
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
  TooltipProvider,
} from '@/components/ui/tooltip'
import type { OsmNote } from '@/types/notes.types'
import NoteComment from './NoteComment.vue'
import ContentActions from '@/components/moderation/ContentActions.vue'
import { noteTarget } from '@/lib/moderation/report-target'
import { useIntegrationsStore } from '@/stores/integrations.store'
import { IntegrationId } from '@/types/integrations.types'

const props = defineProps<{
  note: OsmNote | null
  loading: boolean
  isAuthenticated: boolean
  submittingAction: 'comment' | 'close' | 'reopen' | null
}>()

const emit = defineEmits<{
  close: []
  comment: [text: string]
  'close-note': [text?: string]
  reopen: [text?: string]
}>()

const { t } = useI18n()
const integrationsStore = useIntegrationsStore()

const commentText = ref('')

const noteStatus = computed(() => {
  if (!props.note) return null
  return props.note.status
})

const osmServerUrl = computed(() => {
  const config = integrationsStore.getIntegrationConfig(IntegrationId.OPENSTREETMAP)
  return (config?.serverUrl as string) || 'https://www.openstreetmap.org'
})

const osmNoteUrl = computed(() => {
  if (!props.note) return ''
  return `${osmServerUrl.value}/note/${props.note.id}`
})

function submitComment() {
  if (!commentText.value.trim()) return
  emit('comment', commentText.value.trim())
  commentText.value = ''
}

function handleClose() {
  emit('close-note', commentText.value.trim() || undefined)
  commentText.value = ''
}

function handleReopen() {
  emit('reopen', commentText.value.trim() || undefined)
  commentText.value = ''
}
</script>

<template>
  <div class="min-h-full flex flex-col">
    <DetailPanelLayout class="flex-1">
      <template #title>
        <div class="flex items-center gap-2">
          <div class="relative shrink-0">
            <div
              class="size-7 rounded-full flex items-center justify-center"
              :style="{ backgroundColor: 'hsl(var(--primary))' }"
            >
              <MessageSquareIcon class="size-3.5 text-primary-foreground" />
            </div>
            <CheckCircleIcon
              v-if="noteStatus === 'closed'"
              class="absolute -bottom-0.5 -right-0.5 size-3 text-forest-500 fill-white dark:fill-[#0C0C0C] drop-shadow-sm"
            />
          </div>
          <div class="min-w-0">
            <template v-if="loading">
              <Skeleton class="h-5 w-32" />
            </template>
            <template v-else>
              <h1 class="text-lg font-semibold truncate">
                {{ t('notes.noteTitle', { id: note?.id }) }}
              </h1>
            </template>
          </div>
        </div>
      </template>

      <template #actions>
        <div class="flex items-center gap-2" v-if="!loading && note">
          <ContentActions
            v-if="isAuthenticated"
            :target="noteTarget(note)"
            :report-label="t('moderation.reportNote')"
          />
          <Badge
            :variant="noteStatus === 'open' ? 'success' : 'secondary'"
            class="px-1.5 font-medium"
          >
            {{ noteStatus === 'open' ? t('notes.open') : t('notes.closed') }}
          </Badge>
          <TooltipProvider>
            <Tooltip>
              <TooltipTrigger asChild>
                <Button variant="ghost" size="icon" class="size-8" as-child>
                  <a
                    :href="osmNoteUrl"
                    target="_blank"
                    rel="noopener noreferrer"
                    :aria-label="t('notes.viewOnOsm')"
                  >
                    <ExternalLinkIcon class="size-4" />
                  </a>
                </Button>
              </TooltipTrigger>
              <TooltipContent side="bottom">
                {{ t('notes.viewOnOsm') }}
              </TooltipContent>
            </Tooltip>
          </TooltipProvider>
        </div>
      </template>

      <!-- Loading state -->
      <template v-if="loading">
        <div class="space-y-3">
          <Skeleton class="h-16 w-full" />
          <Skeleton class="h-16 w-full" />
        </div>
      </template>

      <!-- Note content -->
      <template v-else-if="note">
        <!-- Comments thread (scrollable area handled by DetailPanelLayout) -->
        <div class="space-y-3">
          <NoteComment
            v-for="(comment, index) in note.comments"
            :key="index"
            :comment="comment"
          />
        </div>
      </template>
    </DetailPanelLayout>

    <!-- Pinned footer — the comment box stays reachable however long the
         thread gets. -->
    <SheetFooter
      v-if="!loading && note"
      class="border-t border-border/50 bg-background/80 backdrop-blur-xl px-4 py-3 space-y-3"
    >
      <template v-if="isAuthenticated">
        <!-- Open note: comment box + comment/resolve buttons -->
        <div v-if="noteStatus === 'open'" class="space-y-2">
          <Textarea
            v-model="commentText"
            :placeholder="t('notes.commentPlaceholder')"
            :rows="2"
            class="resize-none"
          />
          <div class="flex items-center gap-2">
            <Button
              type="button"
              size="sm"
              :icon="SendIcon"
              :loading="submittingAction === 'comment'"
              :disabled="!commentText.trim() || !!submittingAction"
              @click="submitComment"
            >
              {{ t('notes.comment') }}
            </Button>
            <Button
              type="button"
              size="sm"
              variant="outline"
              :icon="CheckCircleIcon"
              :loading="submittingAction === 'close'"
              :disabled="!!submittingAction"
              @click="handleClose"
            >
              {{
                commentText.trim()
                  ? t('notes.commentAndResolve')
                  : t('notes.resolve')
              }}
            </Button>
          </div>
        </div>

        <!-- Closed note: reopen button only -->
        <div v-else>
          <Button
            type="button"
            size="sm"
            variant="outline"
            :icon="RotateCcwIcon"
            :loading="submittingAction === 'reopen'"
            :disabled="!!submittingAction"
            @click="handleReopen"
          >
            {{ t('notes.reopen') }}
          </Button>
        </div>
      </template>
    </SheetFooter>
  </div>
</template>
