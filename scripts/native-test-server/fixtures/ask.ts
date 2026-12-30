import type { AskThread } from '../../../web/src/types/ask.types'
import { minutesAgo } from './time'

const QUESTIONS: [string, string, number][] = [
  ['rhino market uptown', 'Rhino Market & Deli is at 1500 W Morehead St, open until 10.', 30],
  ['coffee near the light rail', 'Not Just Coffee at 7th Street Public Market is a block from the CTC.', 140],
  ['quiet park for a picnic', 'Freedom Park has shade by the pond and tables near the bandshell.', 300],
  ['brunch in plaza midwood', 'Try Diamond, or Midwood Smokehouse for a later start.', 2 * 1440],
  ['bike route to noda', 'The Cross Charlotte Trail runs most of the way, then 36th Street.', 3 * 1440],
  ['museums open on monday', 'Discovery Place Science is open daily from 10.', 4 * 1440],
  ['tacos open late', 'Tacos El Nevado on Central stays open until 2.', 5 * 1440],
  ['dog friendly breweries', 'Birdsong and NoDa Brewing both have patios that welcome dogs.', 6 * 1440],
  ['rainy day ideas', 'The Mint Museum Uptown and Optimist Hall keep you dry.', 12 * 1440],
  ['farmers market saturday', 'The Charlotte Regional Farmers Market opens at 8 on Saturdays.', 20 * 1440],
  ['live music this weekend', 'The Evening Muse in NoDa has shows Friday and Saturday.', 22 * 1440],
  ['best bbq in town', 'Sweet Lew’s and Jon G’s are the local favourites.', 24 * 1440],
  ['hiking near charlotte', 'Crowders Mountain is 40 minutes west, with views from the summit.', 26 * 1440],
  ['ice cream open now', 'Two Scoops on Central is open until 10.', 28 * 1440],
]

/** Saved Ask conversations across every history group, for the history list. */
export const askThreads = () => ({
  version: 1,
  entries: QUESTIONS.map(([question, text, minutes], i): AskThread => {
    const at = Date.parse(minutesAgo(minutes))
    return {
      id: `ask-thread-${i + 1}`,
      title: question,
      createdAt: at,
      at,
      exchanges: [{ question, text, steps: [], places: [], startedAt: at, finishedAt: at, status: 'done' }],
    }
  }),
})
