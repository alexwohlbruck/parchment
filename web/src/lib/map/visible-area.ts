export interface Rect {
  x: number
  y: number
  width: number
  height: number
}

/** The largest rectangle of the viewport left clear once each obstacle has taken its side. */
export function calculateVisibleArea(
  obstacles: Rect[],
  viewport: { width: number; height: number },
): Rect {
  const viewportWidth = viewport.width
  const viewportHeight = viewport.height

  let availableArea = {
    x: 0,
    y: 0,
    width: viewportWidth,
    height: viewportHeight,
  }

  if (obstacles.length === 0) {
    return availableArea
  }

  for (const obstacle of obstacles) {
    if (
      obstacle.x >= viewportWidth ||
      obstacle.y >= viewportHeight ||
      obstacle.x + obstacle.width <= 0 ||
      obstacle.y + obstacle.height <= 0
    ) {
      continue
    }

    const potentialRects = [
      {
        x: availableArea.x,
        y: availableArea.y,
        width: availableArea.width,
        height: Math.max(0, obstacle.y - availableArea.y),
      },
      {
        x: availableArea.x,
        y: obstacle.y + obstacle.height,
        width: availableArea.width,
        height: Math.max(
          0,
          availableArea.y +
            availableArea.height -
            (obstacle.y + obstacle.height),
        ),
      },
      {
        x: availableArea.x,
        y: availableArea.y,
        width: Math.max(0, obstacle.x - availableArea.x),
        height: availableArea.height,
      },
      {
        x: obstacle.x + obstacle.width,
        y: availableArea.y,
        width: Math.max(
          0,
          availableArea.x +
            availableArea.width -
            (obstacle.x + obstacle.width),
        ),
        height: availableArea.height,
      },
    ]

    const areas = potentialRects.map(rect => rect.width * rect.height)
    const maxAreaIndex = areas.indexOf(Math.max(...areas))

    if (maxAreaIndex !== -1 && areas[maxAreaIndex] > 0) {
      availableArea = potentialRects[maxAreaIndex]
    }
  }

  return availableArea
}
