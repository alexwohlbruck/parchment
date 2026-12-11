import { describe, it, expect, beforeEach, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import DeviceMarker from './DeviceMarker.vue'
import { i18n } from '@/lib/i18n'
import { mapEventBus } from '@/lib/event-bus'
import { DEVICE_FRESH_MS } from '@/lib/devices/devices'

const mountDevice = (ageMs: number, name: string | null = 'Sam’s iPad') =>
  mount(DeviceMarker, {
    props: {
      deviceId: 'd1',
      formFactor: 'tablet',
      name,
      updatedAt: new Date(Date.now() - ageMs),
    },
    global: { plugins: [i18n] },
  })

describe('DeviceMarker', () => {
  beforeEach(() => setActivePinia(createPinia()))

  it('never pulses, so it reads apart from a friend or the location puck', () => {
    expect(mountDevice(0).find('.map-marker-pulse').exists()).toBe(false)
  })

  it('dims once the report is stale', () => {
    expect(mountDevice(60_000).find('.opacity-80').exists()).toBe(false)
    expect(mountDevice(DEVICE_FRESH_MS + 60_000).find('.opacity-80').exists()).toBe(true)
  })

  it('opens the device when tapped', async () => {
    const onClick = vi.fn()
    mapEventBus.on('click:device-marker', onClick)
    await mountDevice(0).find('.cursor-pointer').trigger('click')
    expect(onClick).toHaveBeenCalledWith({ deviceId: 'd1' })
    mapEventBus.off('click:device-marker', onClick)
  })
})
