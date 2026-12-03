/** Readers for the embed's query string, each falling back when a param is absent or unusable. */
export function urlParamReaders(params: URLSearchParams) {
  const num = (key: string, fallback: number) => {
    const v = Number(params.get(key))
    return params.has(key) && Number.isFinite(v) ? v : fallback
  }
  const flag = (key: string, fallback: boolean) =>
    params.has(key)
      ? params.get(key) !== '0' && params.get(key) !== 'false'
      : fallback
  return { num, flag }
}
