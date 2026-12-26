import { describe, expect, it, vi } from 'vitest'
import { ResselPictures, type PictureSource } from '@/services/map/strategies/ressel-pictures'

const source: PictureSource = { type: 'image', url: 'a.png', coordinates: [[-10, 5], [10, 5], [10, -5], [-10, -5]] }
const fading = ['interpolate', ['linear'], ['zoom'], 4, 0.8, 8, 0]

function setUp(zoom = 4) {
  const state = { zoom }
  const picture = { ready: Promise.resolve(), set: vi.fn(async () => {}), remove: vi.fn() }
  const addImage = vi.fn(() => picture)
  const pictures = new ResselPictures(addImage, () => state.zoom)
  pictures.addSource('night', source)
  return { state, picture, addImage, pictures }
}

describe('ResselPictures', () => {
  it('lays a picture at its corners and follows its opacity by zoom', () => {
    const { state, picture, addImage, pictures } = setUp()
    pictures.addLayer({ id: 'night', source: 'night', paint: { 'raster-opacity': fading } })
    expect(addImage).toHaveBeenCalledWith('night', {
      image: 'a.png',
      area: [{ lon: -10, lat: 5 }, { lon: 10, lat: 5 }, { lon: 10, lat: -5 }, { lon: -10, lat: -5 }],
      slot: 'road',
      tone: { opacity: 0.8 },
    })
    pictures.follow()
    expect(picture.set).not.toHaveBeenCalled()
    state.zoom = 6
    pictures.follow()
    expect(picture.set).toHaveBeenCalledWith({ tone: { opacity: 0.4 } })
    state.zoom = 9
    pictures.follow()
    expect(picture.remove).toHaveBeenCalledOnce()
    state.zoom = 4
    pictures.follow()
    expect(addImage).toHaveBeenCalledTimes(2)
  })

  it('draws nothing while hidden, and the newest picture once shown', () => {
    const { addImage, pictures } = setUp()
    pictures.addLayer({ id: 'night', source: 'night', layout: { visibility: 'none' } })
    pictures.getSource('night')!.updateImage({ url: 'b.png' })
    expect(addImage).not.toHaveBeenCalled()
    pictures.setLayoutProperty('night', 'visibility', 'visible')
    expect(addImage).toHaveBeenCalledWith('night', expect.objectContaining({ image: 'b.png', tone: { opacity: 1 } }))
  })

  it('replaces the picture in place', () => {
    const { picture, addImage, pictures } = setUp()
    pictures.addLayer({ id: 'night', source: 'night' })
    pictures.getSource('night')!.updateImage({ url: 'b.png' })
    expect(addImage).toHaveBeenCalledOnce()
    expect(picture.set).toHaveBeenCalledWith(expect.objectContaining({ image: 'b.png' }))
  })
})
