import { beforeEach, describe, expect, it, vi } from 'vitest'
import { createPinia, setActivePinia } from 'pinia'
import { nextTick } from 'vue'

vi.mock('@/stores/command/command.store', () => ({
  useCommandStore: () => ({ commands: [], useCommand: vi.fn() }),
}))
const usage = vi.hoisted(() => ({ record: vi.fn() }))
vi.mock('@/stores/command/command-usage.store', () => ({
  useCommandUsageStore: () => usage,
}))
vi.mock('mousetrap', () => ({ default: { bind: vi.fn() } }))

import { useCommandService } from './command.service'
import { appEventBus } from '@/lib/event-bus'
import type { Command } from '@/types/command.types'

function twoArgumentCommand(action = vi.fn()): Command {
  const argument = (id: string) => ({
    id,
    name: id,
    type: 'string' as const,
    getItems: () => [],
  })
  return {
    id: 'move',
    name: 'Move',
    action,
    arguments: [argument('from'), argument('to')],
  }
}

describe('command service', () => {
  beforeEach(() => {
    setActivePinia(createPinia())
    usage.record.mockClear()
    useCommandService().reset()
  })

  it('runs a command without arguments straight away and records its use', async () => {
    const action = vi.fn()
    await useCommandService().executeCommand({ id: 'ping', name: 'Ping', action })

    expect(action).toHaveBeenCalledWith()
    expect(usage.record).toHaveBeenCalledWith('ping')
    expect(useCommandService().activeCommand.value).toBeNull()
  })

  it('steps through arguments, then runs with all of them and resets', async () => {
    const service = useCommandService()
    const command = twoArgumentCommand()

    await service.executeCommand(command)
    expect(service.activeCommand.value).toStrictEqual(command)
    expect(service.activeArgumentIndex.value).toBe(0)
    expect(service.activeArgument.value?.id).toBe('from')
    expect(command.action).not.toHaveBeenCalled()

    await service.executeCommand(command, 'a')
    expect(service.activeArgument.value?.id).toBe('to')
    expect(service.argumentsList.value).toEqual(['a'])

    await service.executeCommand(command, 'b')
    expect(command.action).toHaveBeenCalledWith('a', 'b')
    expect(service.activeCommand.value).toBeNull()
    expect(service.activeArgumentIndex.value).toBeNull()
    expect(service.argumentsList.value).toEqual([])
  })

  it('opens the palette when a command starts asking for an argument', async () => {
    const opened = vi.fn()
    appEventBus.on('palette:open', opened)
    await useCommandService().executeCommand(twoArgumentCommand())
    await nextTick()
    appEventBus.off('palette:open', opened)

    expect(opened).toHaveBeenCalledTimes(1)
  })

  it('forgets a half-entered command on reset', async () => {
    const service = useCommandService()
    const command = twoArgumentCommand()
    await service.executeCommand(command, 'a')
    service.reset()

    expect(service.activeCommand.value).toBeNull()
    expect(service.activeArgument.value).toBeNull()
    expect(service.argumentsList.value).toEqual([])
    expect(command.action).not.toHaveBeenCalled()
  })

  it('does not record contextual commands or a failing action twice', async () => {
    const action = vi.fn().mockRejectedValue(new Error('no'))
    const error = vi.spyOn(console, 'error').mockImplementation(() => {})
    await useCommandService().executeCommand({
      id: 'ctx',
      name: 'Ctx',
      context: 'Place',
      action,
    })
    error.mockRestore()

    expect(usage.record).not.toHaveBeenCalled()
    expect(useCommandService().activeCommand.value).toBeNull()
  })

  it('keeps the last search query it was given', () => {
    const service = useCommandService()
    expect(service.updateSearchQuery('pizza')).toBe('pizza')
    expect(service.currentSearchQuery.value).toBe('pizza')
  })
})
