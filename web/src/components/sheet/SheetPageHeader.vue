<script setup lang="ts">
import SheetTitleBar from '@/components/sheet/SheetTitleBar.vue'
import { useSheetPage } from '@/composables/sheet/useSheetPage'

defineProps<{
  title: string
}>()

const { popPage } = useSheetPage()
</script>

<template>
  <SheetTitleBar :title="title" class="mb-3" @back="popPage" />
</template>
