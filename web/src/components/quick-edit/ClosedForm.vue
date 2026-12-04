<script setup lang="ts">
import { computed, ref } from 'vue'
import { useI18n } from 'vue-i18n'
import { Button } from '@/components/ui/button'
import { Input } from '@/components/ui/input'
import { DoorClosedIcon, FlaskConicalIcon, TagIcon } from 'lucide-vue-next'
import FormSection from './FormSection.vue'
import TagDiff from './TagDiff.vue'
import { tagDiff } from '@/lib/quick-edit/tag-diff'

const props = defineProps<{
  name: string
  tags: Record<string, string>
  closedTags: Record<string, string>
  submitting: boolean
  sandboxServer?: string | null
}>()

const emit = defineEmits<{
  submit: [comment: string]
  replaced: []
}>()

const { t } = useI18n()

const comment = ref('')

const diff = computed(() => tagDiff(props.tags, props.closedTags))
</script>

<template>
  <div class="flex flex-col gap-3">
    <div class="space-y-1">
      <p class="text-sm font-medium">
        {{ t('quickEdit.closed.title', { name }) }}
      </p>
      <p class="text-sm text-muted-foreground">
        {{ t('quickEdit.closed.description') }}
      </p>
    </div>

    <button
      type="button"
      class="self-start text-sm text-muted-foreground underline-offset-2 hover:text-foreground hover:underline"
      @click="emit('replaced')"
    >
      {{ t('quickEdit.closed.replaced') }}
    </button>

    <FormSection
      :title="t('quickEdit.closed.tagChanges')"
      :icon="TagIcon"
      :filled="diff.length"
    >
      <TagDiff :diff="diff" />
    </FormSection>

    <div class="space-y-2 border-t border-border pt-3">
      <Input
        v-model="comment"
        :placeholder="t('quickEdit.commentPlaceholder')"
        class="h-9 text-sm"
      />
      <p
        v-if="sandboxServer"
        class="flex items-center gap-1.5 text-xs text-muted-foreground"
      >
        <FlaskConicalIcon class="size-3.5 shrink-0" />
        {{ t('quickEdit.sandboxNotice', { server: sandboxServer }) }}
      </p>
    </div>

    <Button
      :icon="DoorClosedIcon"
      :loading="submitting"
      class="w-full"
      @click="emit('submit', comment.trim())"
    >
      {{ t('quickEdit.closed.submit') }}
    </Button>
  </div>
</template>
