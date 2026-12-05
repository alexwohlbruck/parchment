import { describe, test, expect } from 'bun:test'
import { clientIp } from './client-ip'

describe('clientIp', () => {
  const withForwarded = (value: string) =>
    new Request('http://x/', { headers: { 'x-forwarded-for': value } })

  test('takes the address the trusted proxy appended, not one the client sent', () => {
    expect(clientIp(withForwarded('6.6.6.6, 1.2.3.4'), '10.0.0.1', 1)).toBe('1.2.3.4')
  })

  test('counts back one entry per trusted proxy', () => {
    expect(clientIp(withForwarded('6.6.6.6, 1.2.3.4, 10.0.0.2'), '10.0.0.1', 2)).toBe(
      '1.2.3.4',
    )
  })

  test('ignores the header entirely with no trusted proxy', () => {
    expect(clientIp(withForwarded('6.6.6.6'), '1.2.3.4', 0)).toBe('1.2.3.4')
  })

  test('falls back to the socket address without the header', () => {
    expect(clientIp(new Request('http://x/'), '1.2.3.4', 1)).toBe('1.2.3.4')
  })
})
