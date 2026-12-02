/** Fade out the boot splash from index.html once the app has painted. */
export function hideSplash(): void {
  const splash = document.getElementById('splash')
  if (!splash) return
  requestAnimationFrame(() => {
    splash
      .animate([{ opacity: 1 }, { opacity: 0 }], { duration: 250, easing: 'ease-out', fill: 'forwards' })
      .finished.finally(() => splash.remove())
  })
}
