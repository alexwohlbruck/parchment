/** The curve every sheet and the sidebar settle on, as cubic-bezier control points. */
export const SHEET_EASING: [number, number, number, number] = [0.32, 0.72, 0, 1]

export const SHEET_EASING_CSS = `cubic-bezier(${SHEET_EASING.join(', ')})`
