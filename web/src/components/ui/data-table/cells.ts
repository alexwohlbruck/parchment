import { h, type Component } from 'vue'
import { Button } from '@/components/ui/button'

export const plainCode = (text: string) => h('span', { class: 'font-mono text-xs' }, text)

export const quietAction = (icon: Component, label: string, onClick: () => void) =>
  h(Button, {
    variant: 'ghost',
    size: 'icon-sm',
    icon,
    label,
    class: 'text-muted-foreground',
    onClick,
  })
