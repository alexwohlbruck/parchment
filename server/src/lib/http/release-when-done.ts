/** The same response, calling `release` once when its body has been read, failed or been cancelled by the client. */
export function releaseWhenDone(response: Response, release: () => void): Response {
  if (!response.body) {
    release()
    return response
  }
  let released = false
  const once = () => {
    if (released) return
    released = true
    release()
  }
  const reader = response.body.getReader()
  const body = new ReadableStream<Uint8Array>({
    async pull(controller) {
      try {
        const { done, value } = await reader.read()
        if (done) {
          once()
          controller.close()
        } else controller.enqueue(value)
      } catch (err) {
        once()
        controller.error(err)
      }
    },
    cancel(reason) {
      once()
      return reader.cancel(reason)
    },
  })
  return new Response(body, { status: response.status, headers: response.headers })
}
