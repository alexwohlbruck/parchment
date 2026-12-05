/**
 * Splitting numeric values into classes for graduated colour.
 *
 * Every method returns class edges from the minimum to the maximum, strictly
 * ascending — so a column with heavy ties can come back with fewer classes
 * than asked for, which is the honest answer.
 */
import type { CanvasClassMethod } from '@/types/canvas.types'

/** Jenks is quadratic in the number of values; a sample keeps it instant. */
const JENKS_SAMPLE = 1000

/**
 * Inner edges are thresholds and must climb strictly; the last edge is the
 * maximum and may equal the threshold below it, when a class holds one value.
 */
function tidyEdges(edges: number[]): number[] {
  const thresholds = edges
    .slice(0, -1)
    .filter((edge, i, all) => i === 0 || edge > all[i - 1])
  return [...thresholds, edges[edges.length - 1]]
}

function equalInterval(sorted: number[], classes: number): number[] {
  const min = sorted[0]
  const max = sorted[sorted.length - 1]
  const step = (max - min) / classes
  return [
    min,
    ...Array.from({ length: classes - 1 }, (_, i) => min + step * (i + 1)),
    max,
  ]
}

function quantile(sorted: number[], classes: number): number[] {
  const inner = Array.from(
    { length: classes - 1 },
    (_, i) => sorted[Math.floor(((i + 1) * sorted.length) / classes)],
  )
  return [sorted[0], ...inner, sorted[sorted.length - 1]]
}

/** Evenly spaced picks from a sorted array, keeping both ends. */
function sample(sorted: number[], size: number): number[] {
  if (sorted.length <= size) return sorted
  return Array.from(
    { length: size },
    (_, i) => sorted[Math.round((i * (sorted.length - 1)) / (size - 1))],
  )
}

/** Fisher–Jenks natural breaks: minimise the variance within each class. */
function jenks(sorted: number[], classes: number): number[] {
  const data = sample(sorted, JENKS_SAMPLE)
  const n = data.length
  const lower = Array.from({ length: n + 1 }, () => new Array<number>(classes + 1).fill(0))
  const variance = Array.from({ length: n + 1 }, () =>
    new Array<number>(classes + 1).fill(Infinity),
  )
  for (let j = 1; j <= classes; j++) {
    lower[1][j] = 1
    variance[1][j] = 0
  }

  for (let l = 2; l <= n; l++) {
    let sum = 0
    let sumSquares = 0
    let weight = 0
    let v = 0
    for (let m = 1; m <= l; m++) {
      const lowerIndex = l - m + 1
      const value = data[lowerIndex - 1]
      weight++
      sum += value
      sumSquares += value * value
      v = sumSquares - (sum * sum) / weight
      const previous = lowerIndex - 1
      if (previous !== 0) {
        for (let j = 2; j <= classes; j++) {
          if (variance[l][j] >= v + variance[previous][j - 1]) {
            lower[l][j] = lowerIndex
            variance[l][j] = v + variance[previous][j - 1]
          }
        }
      }
    }
    lower[l][1] = 1
    variance[l][1] = v
  }

  const edges = new Array<number>(classes + 1)
  edges[classes] = data[n - 1]
  edges[0] = data[0]
  let k = n
  for (let j = classes; j >= 2; j--) {
    const index = lower[k][j] - 1
    edges[j - 1] = data[index]
    k = index
  }
  return edges
}

export function classBreaks(
  values: number[],
  method: CanvasClassMethod,
  classes: number,
): number[] {
  const finite = values.filter(Number.isFinite)
  if (!finite.length) return []
  const sorted = [...finite].sort((a, b) => a - b)
  if (sorted[0] === sorted[sorted.length - 1]) return [sorted[0], sorted[0]]

  const count = Math.max(1, Math.min(classes, sorted.length))
  const edges =
    method === 'equal'
      ? equalInterval(sorted, count)
      : method === 'jenks'
        ? jenks(sorted, count)
        : quantile(sorted, count)
  return tidyEdges(edges)
}
