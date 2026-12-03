import { h, render, type AppContext, type Component } from 'vue'

let appContext: AppContext | null = null

/** Markers render into the main app's context, so they share its plugins (i18n, pinia) without installing their own. */
export function setMarkerAppContext(context: AppContext): void {
  appContext = context
}

/** Renders a Vue component into a detached element for use as a map marker. */
export function createVueMarkerElement(
  component: Component,
  props: Record<string, any> = {},
): HTMLElement {
  const container = document.createElement('div')
  const vnode = h(component, props)
  vnode.appContext = appContext
  render(vnode, container)
  return container
}

export function destroyVueMarkerElement(element: HTMLElement): void {
  render(null, element)
}
