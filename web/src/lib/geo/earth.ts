/** Sphere that guidance's dead reckoning and the test routes project on. */
export const EARTH_RADIUS_M = 6_371_000

/** Circumference of the mean-radius sphere (6,371,008.8 m). */
export const MEAN_EARTH_CIRCUMFERENCE_M = 2 * Math.PI * 6371008.8

/** WGS84 equatorial circumference, the width of the web-mercator world. */
export const EQUATOR_CIRCUMFERENCE_M = 40075016.686

/** Flat-earth metres in one degree of latitude. */
export const METERS_PER_DEGREE = 111_320
