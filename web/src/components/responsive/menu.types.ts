import type { Component } from 'vue'

export interface MenuItem {
  type: 'item'
  id?: string
  label: string
  icon?: Component
  trailing?: Component
  trailingProps?: Record<string, any>
  disabled?: boolean
  active?: boolean
  variant?: 'default' | 'destructive'
  to?: string
  href?: string
  keepOpen?: boolean
  onSelect?: () => void | Promise<void>
}

export interface MenuSeparator {
  type: 'separator'
  id?: string
}

export interface MenuLabel {
  type: 'label'
  id?: string
  label?: string
  customComponent?: Component
  customProps?: Record<string, any>
}

export interface MenuSubmenu {
  type: 'submenu'
  id?: string
  label: string
  icon?: Component
  disabled?: boolean
  active?: boolean
  searchable?: boolean
  items?: MenuItemDefinition[]
  customComponent?: Component
  customProps?: Record<string, any>
}

export interface MenuCustom {
  type: 'custom'
  id?: string
  component: Component
  props?: Record<string, any>
}

export type MenuItemDefinition =
  | MenuItem
  | MenuSeparator
  | MenuLabel
  | MenuSubmenu
  | MenuCustom
