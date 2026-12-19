<script setup lang="ts">
import { onMounted } from 'vue'
import { useI18n } from 'vue-i18n'
import { SettingsSection } from '@/components/settings'
import { ItemRow } from '@/components/ui/item-row'
import { Button } from '@/components/ui/button'
import { useBlocksStore } from '@/stores/moderation/blocks.store'
import { authorSource } from '@/lib/moderation/author-source'
import { toast } from '@/lib/toast'
import type { UserBlock } from '@/types/moderation.types'
import type { Serialized } from '@server/types/wire.types'

const { t } = useI18n()
const blocksStore = useBlocksStore()

onMounted(() => blocksStore.ensureLoaded())

async function unblock(block: Serialized<UserBlock>) {
  await blocksStore.unblock(block.id)
  toast.success(t('settings.account.blocked.unblocked', { name: block.label }))
}
</script>

<template>
  <SettingsSection id="blocked" :title="t('settings.account.blocked.title')">
    <p v-if="!blocksStore.blocks.length" class="text-sm text-muted-foreground">
      {{ t('settings.account.blocked.empty') }}
    </p>
    <div v-else class="flex flex-col gap-1">
      <ItemRow
        v-for="block in blocksStore.blocks"
        :key="block.id"
        :title="block.label"
        variant="plain"
        has-details
      >
        <template #details="{ detailClass }">
          <span :class="detailClass">{{ authorSource(block.authorKey) }}</span>
        </template>
        <template #trailing>
          <Button size="sm" variant="outline" @click="unblock(block)">
            {{ t('settings.account.blocked.unblock') }}
          </Button>
        </template>
      </ItemRow>
    </div>
  </SettingsSection>
</template>
