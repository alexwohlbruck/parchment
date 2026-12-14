<script setup lang="ts">
import { computed } from 'vue'
import { parseLegalMarkdown } from '@/lib/legal/legal-markdown'
import LegalInline from './LegalInline.vue'

const props = defineProps<{ source: string }>()

const blocks = computed(() => parseLegalMarkdown(props.source))
const HEADING_CLASS = {
  1: 'text-3xl font-semibold tracking-tight',
  2: 'mt-6 text-xl font-semibold',
  3: 'mt-4 text-base font-semibold',
} as const
</script>

<template>
  <article class="flex flex-col gap-4 text-[15px] leading-relaxed">
    <template v-for="(block, index) in blocks" :key="index">
      <component
        :is="`h${block.level}`"
        v-if="block.type === 'heading'"
        :id="block.id"
        :class="HEADING_CLASS[block.level]"
      >
        <LegalInline :content="block.content" />
      </component>
      <p v-else-if="block.type === 'paragraph'"><LegalInline :content="block.content" /></p>
      <ul v-else-if="block.type === 'list'" class="flex list-disc flex-col gap-1.5 pl-5">
        <li v-for="(item, i) in block.items" :key="i"><LegalInline :content="item" /></li>
      </ul>
      <div v-else class="overflow-x-auto rounded-lg border">
        <table class="w-full text-sm">
          <thead class="bg-muted/50 text-left">
            <tr>
              <th v-for="(cell, i) in block.head" :key="i" class="px-3 py-2 font-medium">
                <LegalInline :content="cell" />
              </th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(row, r) in block.rows" :key="r" class="border-t align-top">
              <td v-for="(cell, i) in row" :key="i" class="px-3 py-2"><LegalInline :content="cell" /></td>
            </tr>
          </tbody>
        </table>
      </div>
    </template>
  </article>
</template>
