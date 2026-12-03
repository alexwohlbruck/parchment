import { Globe2Icon } from 'lucide-vue-next'
import type { Component, VNode } from 'vue'
import type { LocationShareState } from '@/lib/friends/share-duration'
import { ZodObject } from 'zod'
import type { ThemeColor } from '@/lib/color/theme-color'
import type { IconPack } from '@/types/icon.types'

export type Icon = typeof Globe2Icon

/** A small icon pinned to the corner of a larger one. */
export interface IconBadge {
  icon?: string
  iconPack?: IconPack
  color?: ThemeColor
}

export enum DialogType {
  Component,
  Confirm,
  Prompt,
  AutoForm,
  Template,
  SignOut,
}

export type AppEvents = {
  'palette:open': void
  'palette:focus': void
  'hotkeys:open': void
  'location-config:changed': { friendHandle: string } & LocationShareState
}

export interface BaseDialogOptions {
  title?: string
  description?: string
  continueText?: string
  cancelText?: string
}

export interface ComponentDialogOptions extends BaseDialogOptions {
  component: Component
  props?: Record<string, any>
  destructive?: boolean
  contentClass?: string
  onContinue?: (payload?: any) => Promise<any>
  footerPrepend?: () => VNode | VNode[]
}

export interface ConfirmDialogOptions extends BaseDialogOptions {
  destructive?: boolean
  onContinue?: (payload?: any) => Promise<any>
}

export interface PromptDialogOptions extends BaseDialogOptions {
  label?: string
  inputProps?: object
  continueText?: string
  cancelText?: string
  defaultValue?: string
  onContinue?: (payload?: any) => Promise<any>
}

export interface AutoFormDialogOptions extends BaseDialogOptions {
  schema: ZodObject<any>
  initialValues?: Record<string, any>
  fieldConfig?: Record<string, any>
  continueText?: string
  cancelText?: string
  defaultValue?: string
  onContinue?: (payload?: any) => Promise<any>
}

export interface TemplateDialogOptions extends BaseDialogOptions {
  template: string
  onContinue?: (payload?: any) => Promise<any>
}

export type DialogOptions =
  | ComponentDialogOptions
  | ConfirmDialogOptions
  | PromptDialogOptions
  | AutoFormDialogOptions
  | TemplateDialogOptions

/** Route-level shaping of the sheet a view opens in (see router `meta.sheet`). */
export interface SheetMeta {
  dismissable?: boolean
  snapPoints?: (number | string)[]
  /** Past this detent the sheet stops shrinking the map's visible area. */
  maxObstructingSnapIndex?: number
}
