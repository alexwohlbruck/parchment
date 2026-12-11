import { readFileSync } from 'node:fs'
import { describe, expect, it } from 'vitest'
import { hslToHex } from '@/lib/color/color-tint'
import { contrastRatio } from '@/lib/color/contrast'
import { ACCENT_COLORS } from '@/lib/theme/themes'

const css = readFileSync('src/styles/themes.css', 'utf8')

function token(selector: string, name: string): string {
  const block = css.match(new RegExp(`^\\${selector} \\{([^}]*)\\}`, 'm'))?.[1]
  const value = block?.match(new RegExp(`--${name}:\\s*([\\d.]+) ([\\d.]+)% ([\\d.]+)%;`))
  if (!value) throw new Error(`No --${name} in ${selector}`)
  return hslToHex(Number(value[1]), Number(value[2]), Number(value[3]))
}

const selectors = ACCENT_COLORS.flatMap(accent => [`.theme-${accent}`, `.theme-${accent}.dark`])

describe('themes.css', () => {
  it.each(selectors)('%s keeps filled-button text at WCAG AA (4.5:1)', selector => {
    const ratio = contrastRatio(token(selector, 'primary'), token(selector, 'primary-foreground'))
    expect(ratio).toBeGreaterThanOrEqual(4.5)
  })
})
