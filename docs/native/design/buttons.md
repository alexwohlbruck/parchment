# Buttons (Apple apps)

One rule set for every button in the iPhone, iPad, Duo and Mac apps. It follows the HIG and Apple Maps: the label colour for everything that moves you around, and the accent for the one thing the screen is for. Every rule is encoded once in `ios/Parchment/components/ui/ActionButton.swift` and `BarItem.swift`; screens use those and never pick a button style or a bar placement themselves. `ButtonRulesTests` fails the build on a stock style named outside `components/ui/`, a navigation or confirm placement outside `BarItem.swift`, and `EditButton`. Horizontal scroll strips follow [strips.md](strips.md).

## Which one to use

| Button | Use | Looks like |
|---|---|---|
| Close in a bar | `CloseItem { … }` in `.toolbar` (`SheetCloseItem` for content sheets) | System glass ✕, label colour |
| Cancel in a form's bar | `CancelItem { … }` | System glass ✕, label colour |
| Confirming bar action: Done, Save, Add, Send | `ConfirmItem("general.save") { … }` (`busy:` shows progress) | System prominent ✓, accent. At most one per bar |
| Edit for a list | `EditItem()` | Pencil, then ✓ while editing |
| Other bar items: Share, Sort, Filter, Add | Stock toolbar `Button`/`Menu` with a title and a symbol, inside `BarItem` (`priority: .high` for frequent or badged ones) | System glass, label colour |
| Less frequent bar actions | `OverflowItems { … }`, or `pageBar`'s `overflow:` | The system overflow menu (`ToolbarOverflowMenu`); the ellipsis is reserved for it |
| The screen's one primary action: Directions, Start, Go, Share location | `.actionButton(.primary)` | Accent-filled glass. At most one per screen |
| Secondary actions beside it: Call, Website, Save, Share, Update | `.actionButton()` | Glass, label colour, same size and shape as the primary |
| A row of equal tiles, Maps' place actions: Directions, Call, Save, Share, More | `ActionTile` (`ActionLabel`) as a button label, `prominent: true` on the primary | 52 pt glass tiles; the prominent one accent-filled, the rest in the label colour |
| Selectable chips: library tabs, route options, stay lengths, frequents | `.chipButton(selected:)` | Filled in the label colour while selected, neutral glass otherwise; capsule; read as selected. Never the accent |
| Close with no bar: place card header, photo viewer, map tools, street view, guidance banners, search's cancel | `CloseButton { … }` | 44 pt glass circle, label colour |
| Floating round controls: locate, layers, compass, 3D, street view swap, undo, Back in a card header | `MapControlButton` or `.glassCircleButton(size:)` | Glass circle, label colour; accent only on a toggled-on glyph |
| Inline actions in a `List` or `Form` | A plain `Button` row (`.borderless` inside a row with other buttons) | Accent text; `role: .destructive` is red text, never filled |
| Clearing a field, a chip or a selection | `ClearButton(label:) { … }` | `xmark.circle.fill`, secondary |
| A row's ⋯ menu | `MoreMenu { … }` | Secondary ellipsis in a 32 pt target |
| A bare glyph that must take a whole target: the Mac pane header's items | `.glyphButton(width:filled:)` | The glyph alone, or in a grey circle with `filled` |

## Rules

1. **Bar items are monochrome.** `BarItem` tints its content `.primary`. Close is always `Button(role: .close)`, through `CloseItem`.
2. **Close never moves.** It follows the HIG order ("Designing for iPhone Duo" › Vertical controls: "Reserve the top of the vertical axis for primary navigation controls, like Back or Close, followed by prominent actions, like Done"):
   - **Vertical bar** (iPhone Duo's cover, and the inner screen in landscape): Close or Cancel at the top, the confirming action directly below it, then the page's groups, then the overflow menu.
   - **Horizontal bar** (every other iPhone, iPad, the Duo's inner screen in portrait): Close at the trailing end, the confirming action just before it, the page's groups before that. Cancel stays leading.
   - `BarSlot` holds the placements: Close takes `.cancellationAction` on a vertical bar and `.topBarPinnedTrailing` on a horizontal one; a confirming action takes `.topBarPinnedTrailing` on a vertical bar and `.confirmationAction` on a horizontal one. The components read `toolbarVerticalEdge`, so a page never decides. The pinned placement holds one item, so nothing else uses it.
3. **Every bar item has a title and a symbol.** Text-only items stay in a horizontal bar on iPhone Duo, so even Save and Cancel carry a symbol; the title shows in the overflow menu and to VoiceOver.
4. **Never put Close in `.confirmationAction`.** The system draws every item in that placement prominent, so a Close there turns into an accent-filled circle. This is what the weather sheet did, and it showed on iPhone Duo's cover, where the bar moves into the status column.
5. **One accent per screen.** The accent marks the single action the screen exists for. Everything else uses the label colour. Guidance keeps Maps' semantic colours on its primary: green for Go, red for End, and the parking sign's blue for parking and bike docks. Those use `.actionButton(.signal)` with their own tint. Text on the accent is always `Theme.primaryForeground`, never white, which is too faint on dark mode's light accents.
6. **Glass, not bordered.** On iOS 26 every content action is Liquid Glass. On the Mac, Catalyst fills the glass style with the tint, so the secondary capsule is bordered there. Circles draw interactive `glassEffect` themselves on every platform, because the glass style sizes its circle from the label.
7. **Over a coloured surface** (guidance's manoeuvre banner, street view's dark imagery), apply `.environment(\.colorScheme, .dark)` to the secondary instead of tinting it white.
8. **Custom tappable content is not a button style choice.** Rows and photos that are buttons use `.plain`, with `PressedRowStyle` or `PressScaleStyle` for press feedback.
9. **The whole target takes the click.** On the Mac, Catalyst draws a `Menu` or glyph `Button` in a stock style (`.borderless`, `.bordered`, or none) as a native control sized to its symbol, ignoring any frame or `contentShape` on the label: a row's ⋯ became 25 × 5 pt and the pane header's actions 13 × 12 pt. Glyph-only buttons and menus use `MoreMenu` or `glyphButton`, which draw the label themselves so the frame is the target. `ButtonRulesTests` fails on an ellipsis menu outside `MoreMenu`, and the Mac end-to-end suite (`ios/scripts/mac-e2e`) fails on any target under 20 × 12 pt.
10. **Toggles are switches.** Catalyst draws a stock `Toggle` as a checkbox, which a hidden label leaves 16 pt to click. Every window root and the Mac pane's host set `.toggleStyle(.switch)`, so a screen never picks a toggle style itself.
11. **A row's controls sit beside its button, never in its label.** A button's label reads as one element, so a ⋯ menu or switch inside it turned the whole row into that menu for VoiceOver, Voice Control and Full Keyboard Access. Rows that open a page use `OpenableRow`, which keeps the trailing controls outside the button.

## Exceptions

- **The Mac pane header** (`PageBar`) draws Back and Close as 28 pt grey circles in the label colour, as Maps.app's panes do, and its page actions as bare glyphs in the same 28 pt targets (`glyphButton`), because Catalyst draws a bordered menu as a pop-up bezel.
- **The offer's countdown Close** (`CountdownCloseButton`) draws its ✕ inside the ring that counts down.
- **Widgets, Live Activities and the watch** follow their own platform's styles and are outside this rule set.
