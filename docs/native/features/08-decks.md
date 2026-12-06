# 08 · 3D bridges and tunnels in the apps

With fork tag `…-terrain.12`, the engine draws the web's 3D bridge decks and tunnel cuts (see [04b-decks-tunnels](04b-decks-tunnels.md)). The apps turn them on the way `applyDecks` in `web/src/services/map/strategies/maplibre-strategy.ts` does. Everything the apps need comes from the exported `controls.json` (`decks`, `tunnels`) and the style's `parchment:deck-palette` metadata, so nothing is restated.

## Behaviour

- **The `objects3d` map setting** is stored with the other map settings and on by default, as on the web (`web/src/stores/map/map.store.ts`).
- **Decks** are wanted when terrain and `objects3d` are both on. While they are wanted:
  - add `controls.decks.tileParam` (`decks=1`) to the detail source's tile URL, the web's `withDeckPieces`
  - set decks with `detailSourceID` from `controls.decks.detailSource`, `deckSourceLayer`, `drawn` from `objects3d`, and `hdRoads` from the map setting
  - let the palette default to the style metadata
- **When decks aren't wanted**, clear them and remove the parameter.
- **Tunnels** follow the same gate:
  - Set them with `tunnelCutsURL` from `controls.tunnels.tiles`, with `{{tiles}}` substituted the way style tile URLs are, and `objects` from `objects3d`.
  - Clear them when the gate is off.
- **Already in the engine:** cover, muting the flat bridges and tunnels, and carving. Don't repeat any of it in the apps.
- **Re-apply after every style load**, and whenever terrain or `objects3d` changes.

## Acceptance checks

1. **Brooklyn Bridge** (40.7061, -73.9969, z16.5, pitch 60, bearing -30): the deck is 3D, with side faces and its promenade. The flat bridge lines are hidden under it. Compare with the web reference.
2. **Tunnel portal:** a real one, chosen by whoever renders the web reference, with its camera noted next to the image. The road enters a cut in the terrain. Compare with the web reference.
3. **Turning off** terrain or `objects3d` at runtime removes the decks and tunnels and brings back the flat bridges and tunnels.
4. **Plan view (pitch 0):** still shows roofs only, and the deck tops are drawn flat with no artefacts.
5. **Unit tests** cover the gate logic, rewriting the tile URL (add and remove), and reading `controls.json`.

## Screenshots

`light-decks-brooklyn`, `dark-decks-brooklyn`, `light-tunnel-portal`

Each is paired with a web reference under `/tmp/parchment-native/web/`.
