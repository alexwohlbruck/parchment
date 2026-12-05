/** Whether a string is a Wikidata item id such as `Q42`. */
export function isWikidataId(id: string): boolean {
  return /^Q[1-9]\d*$/.test(id)
}
