import type { InjectionKey, Ref } from 'vue'

export interface SheetFooterHost {
  target: Ref<HTMLElement | null>
  register: () => void
  unregister: () => void
}

export interface SheetChromeBarClaim {
  acquire: () => void
  release: () => void
}

export type SheetPeekRegister = (owner: symbol, el: HTMLElement | null) => void

export const SHEET_FOOTER: InjectionKey<SheetFooterHost> = Symbol('sheetFooter')
export const SHEET_CHROME_BAR: InjectionKey<Ref<boolean>> =
  Symbol('sheetChromeBar')
export const SHEET_CHROME_BAR_CLAIM: InjectionKey<SheetChromeBarClaim> = Symbol(
  'sheetChromeBarClaim',
)
export const SHEET_PEEK_REGISTER: InjectionKey<SheetPeekRegister> =
  Symbol('sheetPeekRegister')
export const HOME_SHEET_MINIMIZE: InjectionKey<() => void> =
  Symbol('homeSheetMinimize')
export const HOME_SHEET_EXPAND: InjectionKey<() => void> =
  Symbol('homeSheetExpand')
