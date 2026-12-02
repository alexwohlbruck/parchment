/** Edge colour of the app icon, so the launch screen and the icon read as one surface. */
export const SPLASH_BG = '#1a1a1a'

/** Mark size in CSS pixels, shared by the iOS launch images and the boot splash in index.html. */
export const SPLASH_MARK = 112

/** Portrait screens in CSS pixels; iOS only uses a startup image whose media query matches exactly. */
export const APPLE_SCREENS = [
  { width: 440, height: 956, ratio: 3 },
  { width: 420, height: 912, ratio: 3 },
  { width: 402, height: 874, ratio: 3 },
  { width: 430, height: 932, ratio: 3 },
  { width: 393, height: 852, ratio: 3 },
  { width: 428, height: 926, ratio: 3 },
  { width: 390, height: 844, ratio: 3 },
  { width: 375, height: 812, ratio: 3 },
  { width: 414, height: 896, ratio: 3 },
  { width: 414, height: 896, ratio: 2 },
  { width: 375, height: 667, ratio: 2 },
  { width: 1024, height: 1366, ratio: 2 },
  { width: 834, height: 1194, ratio: 2 },
  { width: 820, height: 1180, ratio: 2 },
  { width: 810, height: 1080, ratio: 2 },
  { width: 744, height: 1133, ratio: 2 },
]

export function appleSplashFile({ width, height, ratio }) {
  return `splash/apple-${width * ratio}x${height * ratio}.png`
}

export function appleSplashLinks() {
  return APPLE_SCREENS.map(
    screen =>
      `<link rel="apple-touch-startup-image" href="/${appleSplashFile(screen)}" media="(device-width: ${screen.width}px) and (device-height: ${screen.height}px) and (-webkit-device-pixel-ratio: ${screen.ratio}) and (orientation: portrait)" />`,
  ).join('\n    ')
}
