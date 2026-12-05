import { h } from 'vue'

export const plainCode = (text: string) => h('span', { class: 'font-mono text-xs' }, text)
