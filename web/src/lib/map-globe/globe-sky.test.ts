import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { CustomRenderMethodInput, Map } from 'maplibre-gl'
import { GlobeSky } from './globe-sky'
import { moonPosition } from './moon'
import { globeSunDirection } from '@/lib/map-daynight/daynight'

function context() {
  const calls = {
    createProgram: vi.fn(() => ({})), createShader: vi.fn(() => ({})),
    shaderSource: vi.fn(), compileShader: vi.fn(), getShaderParameter: vi.fn(() => true),
    deleteShader: vi.fn(), attachShader: vi.fn(), linkProgram: vi.fn(),
    getProgramParameter: vi.fn((_program: unknown, _status: number) => true), deleteProgram: vi.fn(), getExtension: vi.fn((): unknown => null),
    createVertexArray: vi.fn(() => ({})), deleteVertexArray: vi.fn(),
    getUniformLocation: vi.fn((_program, name) => name),
    useProgram: vi.fn(), bindVertexArray: vi.fn(), disable: vi.fn(), enable: vi.fn(),
    depthMask: vi.fn(), blendFunc: vi.fn(), uniformMatrix4fv: vi.fn(), uniformMatrix3fv: vi.fn(), uniform1f: vi.fn(), uniform3fv: vi.fn(), uniform1i: vi.fn(),
    activeTexture: vi.fn(), createTexture: vi.fn(() => ({})), bindTexture: vi.fn(), texImage2D: vi.fn(),
    texParameteri: vi.fn(), generateMipmap: vi.fn(), deleteTexture: vi.fn(),
    drawArrays: vi.fn(), getShaderInfoLog: vi.fn(() => 'compile error'),
  }
  return { calls, gl: calls as unknown as WebGL2RenderingContext }
}

const input = (transition: number) => ({
  defaultProjectionData: { projectionTransition: transition, mainMatrix: new Float32Array(16) },
}) as unknown as CustomRenderMethodInput

const map = (zoom = 2) => ({ getZoom: () => zoom, getPixelRatio: () => 2, getLayer: () => undefined }) as unknown as Map

beforeEach(() => {
  vi.useFakeTimers()
  vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})))
})
afterEach(() => {
  vi.useRealTimers()
  vi.unstubAllGlobals()
})

describe('GlobeSky', () => {
  it('does no GPU work for Mercator or a close map view', () => {
    const { gl, calls } = context()
    const sky = new GlobeSky()
    sky.onAdd(map(), gl)
    sky.render(gl, input(0))
    sky.onRemove(map(), gl)
    sky.onAdd(map(6), gl)
    sky.render(gl, input(1))
    expect(calls.drawArrays).not.toHaveBeenCalled()
    expect(calls.useProgram).not.toHaveBeenCalled()
    expect(calls.createProgram).not.toHaveBeenCalled()
    expect(fetch).not.toHaveBeenCalled()
    sky.onRemove(map(), gl)
  })

  it('fades the globe effect while preserving display pixel density', () => {
    const { gl, calls } = context()
    const sky = new GlobeSky()
    const inverse = new Float32Array(16)
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => inverse }) }),
    })
    sky.onAdd(map(5), gl)
    sky.render(gl, input(1))
    expect(calls.uniform1f).toHaveBeenCalledWith('u_opacity', 0.5)
    expect(calls.uniform1f).toHaveBeenCalledWith('u_pixel_ratio', 2)
    expect(calls.uniformMatrix4fv).toHaveBeenCalledWith('u_inverse', false, inverse)
    expect(calls.depthMask).toHaveBeenCalledWith(false)
    expect(calls.drawArrays).toHaveBeenCalledOnce()
    sky.onRemove(map(), gl)
  })

  it('uses the Day & Night toggle and keeps satellite nights darker', () => {
    const { gl, calls } = context()
    let visible = true
    const host = {
      getZoom: () => 2, getPixelRatio: () => 1,
      getLayer: () => ({}), getLayoutProperty: () => visible ? 'visible' : 'none',
    } as unknown as Map
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => new Float32Array(16) }) }),
    })
    vi.stubGlobal('fetch', vi.fn(() => new Promise(() => {})))
    const sky = new GlobeSky(() => true)
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    expect(calls.uniform1f).toHaveBeenCalledWith('u_lighting', 1)
    expect(calls.uniform1f).toHaveBeenCalledWith('u_night_brightness', 0.09)
    expect(calls.uniform3fv).toHaveBeenCalledWith('u_moon', moonPosition(new Date()))
    visible = false
    sky.render(gl, input(1))
    expect(calls.uniform1f).toHaveBeenCalledWith('u_lighting', 0)
    sky.onRemove(host, gl)
  })

  it('releases resources on a style change and can be added again', () => {
    const { gl, calls } = context()
    const sky = new GlobeSky()
    sky.onAdd(map(), gl)
    sky.render(gl, input(1))
    expect(calls.deleteShader).toHaveBeenCalledTimes(2)
    sky.onRemove(map(), gl)
    expect(calls.deleteProgram).toHaveBeenCalledOnce()
    expect(calls.deleteVertexArray).toHaveBeenCalledOnce()
    sky.render(gl, input(1))
    expect(calls.drawArrays).toHaveBeenCalledOnce()
    sky.onAdd(map(), gl)
    sky.render(gl, input(1))
    expect(calls.createProgram).toHaveBeenCalledTimes(2)
    sky.onRemove(map(), gl)
  })

  it('keeps cloud and ocean imagery off the standard map but lights its cities', () => {
    const { gl, calls } = context()
    const host = {
      getZoom: () => 2, getPixelRatio: () => 1,
      getLayer: () => ({}), getLayoutProperty: () => 'visible',
    } as unknown as Map
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => new Float32Array(16) }) }),
    })
    let satellite = true
    const sky = new GlobeSky(() => satellite)
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    expect(vi.mocked(fetch).mock.calls.some(([url]) => /clouds\.(webp|jpg)/.test(String(url)))).toBe(true)
    vi.mocked(fetch).mockClear()
    satellite = false
    sky.render(gl, input(1))
    expect(calls.uniform1f).toHaveBeenCalledWith('u_cloud_blend', 0)
    expect(calls.uniform1f).toHaveBeenCalledWith('u_ocean_blend', 0)
    expect(calls.uniform1f).toHaveBeenCalledWith('u_moon_visible', 0)
    expect(calls.uniform1f).toHaveBeenCalledWith('u_night_brightness', 0.16)
    expect(fetch).not.toHaveBeenCalled()
    sky.onRemove(host, gl)
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    const urls = vi.mocked(fetch).mock.calls.map(([url]) => String(url))
    expect(urls.some(url => /clouds|ocean-mask/.test(url))).toBe(false)
    expect(urls.some(url => /night-lights/.test(url))).toBe(true)
    sky.onRemove(host, gl)
  })

  it('cancels pending globe imagery and releases all texture slots on removal', () => {
    const { gl, calls } = context()
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => new Float32Array(16) }) }),
    })
    const sky = new GlobeSky(() => true)
    sky.onAdd(map(), gl)
    sky.render(gl, input(1))
    const requests = vi.mocked(fetch).mock.calls
    expect(requests.some(([url]) => /clouds\.(webp|jpg)/.test(String(url)))).toBe(true)
    expect(calls.uniform1i).toHaveBeenCalledWith('u_clouds', 3)
    sky.onRemove(map(), gl)
    for (const [, options] of requests) expect(options?.signal?.aborted).toBe(true)
    expect(calls.deleteTexture).toHaveBeenCalledTimes(6)
  })

  it('refreshes an idle satellite sky and resumes with current lunar coordinates', () => {
    const { gl, calls } = context()
    const host = { ...map(), triggerRepaint: vi.fn() } as unknown as Map
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => new Float32Array(16) }) }),
    })
    vi.setSystemTime(new Date('2026-10-10T15:50:00Z'))
    const sky = new GlobeSky(() => true)
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    expect(calls.uniform3fv).toHaveBeenCalledWith('u_moon', moonPosition(new Date()))
    vi.advanceTimersByTime(60_000)
    expect(host.triggerRepaint).toHaveBeenCalledOnce()
    vi.setSystemTime(new Date('2026-10-26T04:12:00Z'))
    document.dispatchEvent(new Event('visibilitychange'))
    expect(host.triggerRepaint).toHaveBeenCalledTimes(2)
    sky.render(gl, input(1))
    expect(calls.uniform3fv).toHaveBeenLastCalledWith('u_sun', expect.any(Array))
    expect(calls.uniform3fv).toHaveBeenCalledWith('u_moon', moonPosition(new Date()))
    sky.onRemove(host, gl)
    vi.advanceTimersByTime(60_000)
    document.dispatchEvent(new Event('visibilitychange'))
    expect(host.triggerRepaint).toHaveBeenCalledTimes(2)
  })

  it('skips drawing until its program has finished compiling', () => {
    const { gl, calls } = context()
    let complete = false
    calls.getExtension.mockReturnValue({ COMPLETION_STATUS_KHR: 1 })
    calls.getProgramParameter.mockImplementation((_program, status) => status !== 1 || complete)
    const host = { ...map(), triggerRepaint: vi.fn() } as unknown as Map
    const sky = new GlobeSky()
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    expect(calls.drawArrays).not.toHaveBeenCalled()
    expect(host.triggerRepaint).toHaveBeenCalled()
    complete = true
    sky.render(gl, input(1))
    expect(calls.drawArrays).toHaveBeenCalledOnce()
    sky.onRemove(host, gl)
  })

  it('places the sun and moon for the time it is given rather than the clock', () => {
    const { gl, calls } = context()
    const host = { ...map(), triggerRepaint: vi.fn() } as unknown as Map
    vi.stubGlobal('DOMMatrix', {
      fromFloat32Array: () => ({ inverse: () => ({ toFloat32Array: () => new Float32Array(16) }) }),
    })
    const chosen = new Date('2026-06-21T03:00:00Z')
    const sky = new GlobeSky(() => true, () => false, () => chosen)
    sky.onAdd(host, gl)
    sky.render(gl, input(1))
    expect(calls.uniform3fv).toHaveBeenCalledWith('u_sun', globeSunDirection(chosen))
    expect(calls.uniform3fv).toHaveBeenCalledWith('u_moon', moonPosition(chosen))
    sky.onRemove(host, gl)
  })

  it('stops its clock for an owner whose map closes without telling it', () => {
    vi.useFakeTimers()
    const { gl } = context()
    const sky = new GlobeSky(() => false)
    sky.onAdd(map(), gl)
    expect(vi.getTimerCount()).toBe(1)
    sky.detach()
    expect(vi.getTimerCount()).toBe(0)
    vi.useRealTimers()
  })
})
