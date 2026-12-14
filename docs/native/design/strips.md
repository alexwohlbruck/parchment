# Horizontal strips (Apple apps)

One rule for every horizontally scrolling row in the iPhone, iPad, Duo and Mac apps: Library's tabs, search's filters, the dashboard's Home and Work places, photo galleries, nearby categories, departures, service alerts and the like. It follows the HIG's *Scroll views* and *Designing for iPhone Duo* pages. The rule is encoded once in `ios/Parchment/components/ui/HorizontalStrip.swift`; a strip is a `ScrollView(.horizontal)` with `.horizontalStrip()` and nothing else.

## Rules

1. **No fades, gradients, masks or blurs.** "Displaying partial content at the edge of a view indicates that there's more content in that direction" (HIG, Scroll views). The partly visible last item is the cue.
2. **Edge effects only behind floating UI, and only the system's.** "Only use a scroll edge effect when a scroll view is behind floating interface elements", and "prefer the automatic scroll edge effect style". On iPhone Duo the floating UI is the vertical bar; real toolbar items there (Close, the account button, page actions) get the system's treatment for free. Never draw one by hand.
3. **Bleed to the edge, never under the bar.** A strip scrolls out to its card's or the screen's edge, but its visible area ends at the side safe area: on the Duo it stops at the vertical bar's leading edge, in line with the search field and the rows, so no item rests under the bar. It clips only its sides (`scrollClipDisabled()` with `HorizontalClip`), so glass and shadows still spill above and below it.
4. **First item on the content margin.** `contentMargins(.horizontal, margin, for: .scrollContent)`; a strip inside a padded container cancels the padding (`.padding(.horizontal, -16)`) rather than adding its own.
5. **Last item scrolls fully into view.** The trailing content margin leaves the last item a margin clear of the strip's end, which on the Duo is the bar's edge.
6. **The selected item is in view.** A strip that selects (Library's tabs) scrolls the selection to the centre when it opens and when it changes.

## Pinned headers

A scroll view under a pinned title (a place's name, Directions' stops, Library's tabs) uses `.pinnedHeader()` from `components/ui/PinnedHeader.swift`: the soft system edge at rest, with no dividing line, as Maps' cards have it, and the hard edge only once rows have scrolled under the title.
