// Writes the layer editor's style property catalogue (`web/src/lib/layers/editor/style-spec-catalogue.ts`) as JSON for
// the native apps, so they never restate it (docs/native/features/27-route-builder-layer-editor.md). Run from the repo root:
//   bun scripts/export-native-style-catalogue.ts
import { writeFileSync } from 'node:fs'
import { join } from 'node:path'
import {
  LAYER_KINDS_BY_SOURCE,
  LAYER_PROPERTIES,
  LAYER_SECTIONS,
  STYLE_LAYER_KINDS,
  STYLE_SOURCE_KINDS,
} from '../web/src/lib/layers/editor/style-spec-catalogue'

const root = join(import.meta.dir, '..')
const catalogue = {
  layerKinds: STYLE_LAYER_KINDS,
  sourceKinds: STYLE_SOURCE_KINDS,
  layerKindsBySource: LAYER_KINDS_BY_SOURCE,
  sections: LAYER_SECTIONS,
  properties: LAYER_PROPERTIES,
}
const json = `${JSON.stringify(catalogue, null, 1)}\n`
for (const path of ['ios/Parchment/Resources/style-spec-catalogue.json', 'android/app/src/main/assets/style-spec-catalogue.json']) {
  writeFileSync(join(root, path), json)
}
