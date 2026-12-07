package app.parchment.services.realtime

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * OkHttp's WebSocket. The client's `pingInterval` sends the app's heartbeat and fails a socket whose
 * pong is missing when the next ping is due, which reaches the service as a close.
 */
class OkHttpRealtimeTransport(private val client: OkHttpClient) : RealtimeTransport {
    override fun open(url: String, listener: RealtimeListener): RealtimeSocket {
        val socket = client.newWebSocket(Request.Builder().url(url).build(), object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) = listener.onOpen()

            override fun onMessage(webSocket: WebSocket, text: String) = listener.onText(text)

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                webSocket.close(1000, null)
                listener.onClosed()
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) = listener.onClosed()

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = listener.onClosed()
        })
        return object : RealtimeSocket {
            override fun send(text: String) = socket.send(text)

            override fun close(code: Int, reason: String) {
                if (!socket.close(code, reason)) socket.cancel()
            }
        }
    }
}
