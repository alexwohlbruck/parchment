import { h } from 'vue'
import type { LucideIcon } from 'lucide-vue-next'
import { Button } from '@/components/ui/button'

export const plainCode = (text: string) => h('span', { class: 'font-mono text-xs' }, text)

export const quietAction = (icon: LucideIcon, description: string, onClick: () => void) =>
  h(Button, {
    variant: 'ghost',
    size: 'icon-sm',
    icon,
    description,
    class: 'text-muted-foreground',
    onClick,
  })
