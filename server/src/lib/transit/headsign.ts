const DIRECTION_WORD = /^(in|out|north|south|east|west)(bound)?$|^(counter|anti)?clockwise$/i

/** Feeds that sign a trip only "Inbound" or "Northbound" say nothing about where it goes. */
export function isDirectionWord(headsign: string): boolean {
  return DIRECTION_WORD.test(headsign.trim())
}

/** The headsign, or the first named place when the feed's headsign is only a direction. */
export function riderHeadsign(
  headsign: string | undefined,
  ...places: Array<string | null | undefined>
): string | undefined {
  if (!headsign || !isDirectionWord(headsign)) return headsign
  return places.find((p) => p && !isDirectionWord(p)) ?? headsign
}
