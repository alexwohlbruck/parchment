import { describe, it, expect, vi } from 'vitest'
import { mount } from '@vue/test-utils'
import TripScheduleRow from './TripScheduleRow.vue'
import TripBar from './TripBar.vue'

vi.mock('@/services/map/map.service', () => ({
  useMapService: () => ({ showTripOnHover: vi.fn() }),
}))
vi.mock('@/composables/useUnits', () => ({
  useUnits: () => ({ formatDistance: (m: number) => `${(m / 1609).toFixed(1)} mi` }),
}))
vi.mock('vue-i18n', async importOriginal => ({
  ...(await importOriginal<typeof import('vue-i18n')>()),
  useI18n: () => ({
    t: (key: string, args?: Record<string, unknown>) =>
      args ? `${key} ${JSON.stringify(args)}` : key,
  }),
}))
// Icons → trivial stub components so getSegmentIcon/getModeIcon resolve
vi.mock('@/components/directions/travel-mode-icons', () => ({
  getSegmentIcon: () => ({ template: '<i class="seg-icon" />' }),
  getModeIcon: () => ({ template: '<i class="mode-icon" />' }),
  getTripTypeIcon: () => ({ template: '<i class="mode-icon" />' }),
}))
vi.mock('@/lib/directions/travel-mode-colors', () => ({
  getTravelModeCssClass: (m: string) => `mode-${m}`,
  getTravelModeColor: () => '#888',
}))

function seg(partial: Record<string, unknown>) {
  return {
    id: Math.random().toString(36).slice(2),
    startTime: new Date('2026-06-12T14:00:00Z'),
    endTime: new Date('2026-06-12T14:05:00Z'),
    duration: 300,
    distance: 400,
    legIndex: 0,
    ...partial,
  }
}

function mountTrip(segments: Record<string, unknown>[]) {
  return mount(TripScheduleRow, {
    props: {
      trip: {
        id: 't1',
        mode: 'transit',
        summary: { totalDuration: 1800, totalDistance: 9000 },
        segments,
      } as never,
      timelineStart: new Date('2026-06-12T13:55:00Z'),
      pxPerMinute: 8,
      sidebarWidth: 80,
      barAreaWidth: 280,
    },
  })
}

describe('TripScheduleRow timeline rendering', () => {
  it('renders transit legs as rides and walking as the dashed track (no pill)', () => {
    const wrapper = mountTrip([
      seg({ mode: 'walking' }),
      seg({ mode: 'transit', lineName: 'Q', lineColor: 'FCCC0A', lineTextColor: '000000', routeType: 'subway', headsign: 'Coney Island' }),
      seg({ mode: 'walking' }),
    ])
    // Two walk segments + one transit ⇒ exactly one ride bar rendered
    expect(wrapper.findAll('[data-bar]').length).toBe(1)
    // The single pill shows the line name
    expect(wrapper.text()).toContain('Q')
    // Walking is not drawn as a ride anywhere
    const walkLabels = wrapper.findAll('.mode-walking')
    expect(walkLabels.length).toBe(0)
  })

  it('leads a transit trip with its direction instead of its type', () => {
    const wrapper = mountTrip([
      seg({ mode: 'walking' }),
      seg({ mode: 'transit', lineName: 'A', headsign: 'Inwood-207 St', routeType: 'subway' }),
      seg({ mode: 'walking' }),
    ])
    // toward key is rendered (i18n stub echoes key+args)
    expect(wrapper.text()).toContain('directions.toward')
    expect(wrapper.text()).toContain('Inwood-207 St')
    expect(wrapper.text()).not.toContain('directions.tripTypes')
  })

  it('dashes a transfer walk up to its wait and leaves the wait bare', () => {
    // 420s transfer segment = 255s walking + 165s waiting (server-computed).
    const wrapper = mountTrip([
      seg({ mode: 'transit', lineName: '2', routeType: 'subway', endTime: new Date('2026-06-12T14:00:00Z') }),
      seg({
        mode: 'walking',
        startTime: new Date('2026-06-12T14:00:00Z'),
        endTime: new Date('2026-06-12T14:07:00Z'),
        duration: 420,
        distance: 345,
        waitSeconds: 165,
      }),
      seg({ mode: 'transit', lineName: 'F', routeType: 'subway', startTime: new Date('2026-06-12T14:07:00Z') }),
    ])
    const walks = wrapper.findAll('[data-walk]')
    expect(walks.length).toBe(1)
    const walkWidth = parseFloat((walks[0].element as HTMLElement).style.width)
    expect(walkWidth).toBeCloseTo((255 / 60) * 8)
  })

  it('dashes the whole of an access walk with no absorbed wait', () => {
    const wrapper = mountTrip([
      seg({ mode: 'walking', duration: 600, distance: 800 }),
      seg({ mode: 'transit', lineName: 'Q', routeType: 'subway', duration: 600 }),
    ])
    expect(wrapper.findAll('[data-walk]').length).toBe(1)
  })

  it('renders a walking-only trip as a single ride, not the dashed track', () => {
    const wrapper = mountTrip([
      seg({ mode: 'walking', duration: 600, distance: 800 }),
    ])
    expect(wrapper.findAll('[data-walk]').length).toBe(0)
    const bars = wrapper.findAll('[data-bar]')
    expect(bars.length).toBe(1)
    // Walking-mode bar (mocked getTravelModeCssClass → "mode-walking")
    expect(bars[0].classes()).toContain('mode-walking')
  })

  it('labels trips by combination type, not longest mode', () => {
    // Long walks + subway: walking dominates by duration, but the trip is
    // transit — labelled "Transit & Walking" (mocked t echoes the key).
    const longWalks = mountTrip([
      seg({ mode: 'walking', duration: 600 }),
      seg({ mode: 'transit', lineName: 'Q', routeType: 'subway', duration: 400 }),
      seg({ mode: 'walking', duration: 500 }),
    ])
    expect(longWalks.text()).toContain('directions.tripTypes.transitWalking')

    // Short access walks: plain "Transit"
    const shortWalks = mountTrip([
      seg({ mode: 'walking', duration: 120 }),
      seg({ mode: 'transit', lineName: 'Q', routeType: 'subway', duration: 1500 }),
      seg({ mode: 'walking', duration: 100 }),
    ])
    expect(shortWalks.text()).toContain('directions.tripTypes.transit')
    expect(shortWalks.text()).not.toContain('transitWalking')

    // Drive + transit: Park & Ride
    const pnr = mountTrip([
      seg({ mode: 'driving', duration: 600 }),
      seg({ mode: 'walking', duration: 100 }),
      seg({ mode: 'transit', lineName: '4', routeType: 'subway', duration: 900 }),
    ])
    expect(pnr.text()).toContain('directions.tripTypes.parkAndRide')

    // Shared bike egress: Transit & Bike Share
    const share = mountTrip([
      seg({ mode: 'transit', lineName: 'A', routeType: 'subway', duration: 900 }),
      seg({ mode: 'cycling', duration: 300, sharedMobilityDetails: { vehicleType: 'bike', provider: 'Citi Bike' } }),
    ])
    expect(share.text()).toContain('directions.tripTypes.transitBikeShare')

    // Direct shared bike (no transit): Bike Share, not Cycling or Scootershare
    const directShare = mountTrip([
      seg({ mode: 'walking', duration: 120 }),
      seg({ mode: 'cycling', duration: 900, ownership: 'shared', sharedMobilityDetails: { vehicleType: 'bike', provider: 'Citi Bike' } }),
      seg({ mode: 'walking', duration: 100 }),
    ])
    expect(directShare.text()).toContain('directions.tripTypes.bikeshare')
  })

  it('renders a ride per vehicle leg for multi-transfer trips', () => {
    const wrapper = mountTrip([
      seg({ mode: 'walking' }),
      seg({ mode: 'transit', lineName: 'B49', routeType: 'bus' }),
      seg({ mode: 'walking' }),
      seg({ mode: 'transit', lineName: 'A', routeType: 'subway' }),
      seg({ mode: 'walking' }),
    ])
    expect(wrapper.findAll('[data-bar]').length).toBe(2)
    expect(wrapper.text()).toContain('B49')
    expect(wrapper.text()).toContain('A')
  })
})
