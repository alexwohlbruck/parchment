export function isLocalDevHost(host: string): boolean {
  if (process.env.NODE_ENV === 'production') return false
  const h = host.replace(/:\d+$/, '').toLowerCase()
  return h === 'localhost' || h === '127.0.0.1' || h === '::1'
}

export function enforceHttpsDomain(domain: string): void {
  if (isLocalDevHost(domain)) return
  if (domain.startsWith('http://')) {
    throw new Error('Federation requires HTTPS peers')
  }
}
