import { describe, expect, test } from 'bun:test'
import { openWeatherMapLanguage } from './weather-language'

describe('openWeatherMapLanguage', () => {
  test('passes supported codes through', () => {
    expect(openWeatherMapLanguage('es')).toBe('es')
    expect(openWeatherMapLanguage('pt-BR')).toBe('pt_br')
    expect(openWeatherMapLanguage('zh_TW')).toBe('zh_tw')
  })

  test('drops a region the provider has no variant for', () => {
    expect(openWeatherMapLanguage('en-US')).toBe('en')
    expect(openWeatherMapLanguage('fr-CA')).toBe('fr')
  })

  test('falls back to English for anything else', () => {
    expect(openWeatherMapLanguage(undefined)).toBe('en')
    expect(openWeatherMapLanguage('xx')).toBe('en')
    expect(openWeatherMapLanguage('en&appid=stolen')).toBe('en')
  })
})
