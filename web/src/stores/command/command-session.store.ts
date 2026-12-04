import { computed, ref } from 'vue'
import { defineStore } from 'pinia'
import type { ArgumentType, Command } from '@/types/command.types'

export const useCommandSessionStore = defineStore('command-session', () => {
  const activeCommand = ref<Command | null>(null)
  const activeArgumentIndex = ref<number | null>(null)
  const activeArgument = computed(() => {
    if (activeCommand.value && activeArgumentIndex.value !== null) {
      return activeCommand.value.arguments?.[activeArgumentIndex.value]
    }
    return null
  })
  const argumentsList = ref<ArgumentType[]>([])
  const currentSearchQuery = ref('')

  return {
    activeCommand,
    activeArgumentIndex,
    activeArgument,
    argumentsList,
    currentSearchQuery,
  }
})
