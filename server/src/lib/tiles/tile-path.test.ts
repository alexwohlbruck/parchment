import { describe, expect, test } from 'bun:test'
import {
  isBridgeModelFile,
  isGoogle3dPath,
  isLandmarkModelFile,
  isPortolanPath,
  isSourceName,
  isTileSource,
  isTileCoord,
} from './tile-path'

describe('tile path checks', () => {
  test('tile coordinates are plain digits, every one of them', () => {
    expect(isTileCoord('14', '4823', '6160')).toBe(true)
    expect(isTileCoord('14', '4823', '6160.pbf')).toBe(false)
    expect(isTileCoord('-1')).toBe(false)
    expect(isTileCoord('12345678901')).toBe(false)
  })

  test('source names allow letters, digits, dash and underscore', () => {
    expect(isSourceName('mly1_public', '2')).toBe(true)
    expect(isSourceName('a/b')).toBe(false)
    expect(isSourceName('')).toBe(false)
    expect(isSourceName('x'.repeat(65))).toBe(false)
  })

  test('takes a few tile sources joined by commas', () => {
    expect(isTileSource('detail')).toBe(true)
    expect(isTileSource('street_trees,tree_rows')).toBe(true)
    expect(isTileSource('street_trees,')).toBe(false)
    expect(isTileSource('street_trees,../admin')).toBe(false)
    expect(isTileSource(Array(9).fill('a').join(','))).toBe(false)
  })

  test('3D tile paths are the root or a file under a dataset', () => {
    expect(isGoogle3dPath('root.json')).toBe(true)
    expect(isGoogle3dPath('datasets/abc-1/files/node_0.glb')).toBe(true)
    expect(isGoogle3dPath('datasets/abc/files/x.png')).toBe(false)
    expect(isGoogle3dPath('datasets/abc/../root.json')).toBe(false)
  })

  test('landmark models carry a 12-digit content hash', () => {
    expect(isLandmarkModelFile('eiffel-tower.0123456789ab.glb')).toBe(true)
    expect(isLandmarkModelFile('eiffel-tower.glb')).toBe(false)
    expect(isLandmarkModelFile('Eiffel.0123456789ab.glb')).toBe(false)
  })

  test('bridge meshes are named by a sha256', () => {
    expect(isBridgeModelFile(`${'a'.repeat(64)}.brm`)).toBe(true)
    expect(isBridgeModelFile(`${'a'.repeat(63)}.brm`)).toBe(false)
  })

  test('portolan paths are json or mvt with no escape', () => {
    expect(isPortolanPath('index.json')).toBe(true)
    expect(isPortolanPath('mta/12/1205/1539.mvt')).toBe(true)
    expect(isPortolanPath('mta/../../secret.json')).toBe(false)
    expect(isPortolanPath('mta/style.css')).toBe(false)
  })
})
