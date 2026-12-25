package app.parchment.components.map.engine

import dev.ressel.ResselMap
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** Gets the map's files with the app's own client. The proxy needs no sign-in, so none is sent anywhere. */
internal class ResselNetwork(client: OkHttpClient) {
    private val client = client.newBuilder().followRedirects(false).build()
    private val running = ConcurrentHashMap<Long, Call>()

    fun fetch(map: ResselMap, id: Long, url: String) {
        // Not an address, so there is nothing to try again; answered off the caller's thread, which may be the map's.
        val address = url.toHttpUrlOrNull() ?: return client.dispatcher.executorService.execute { map.answer(id, 404, NOTHING, "no-store", 0.0) }
        val call = client.newCall(Request.Builder().url(address).build())
        running[id] = call
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                running.remove(id)
                map.answer(id, 0, NOTHING, "", 0.0)
            }

            override fun onResponse(call: Call, response: Response) {
                running.remove(id)
                val body = try {
                    response.use { it.body.bytes() }
                } catch (_: IOException) {
                    return map.answer(id, 0, NOTHING, "", 0.0)
                }
                // Some hosts answer for a missing file with a page.
                val page = response.header("Content-Type")?.startsWith("text/html") == true
                val status = if (page && response.code == 200) 404 else response.code
                val wait = response.header("Retry-After")?.toDoubleOrNull() ?: 0.0
                map.answer(id, status.toLong(), if (status == 200) body else NOTHING, response.header("Cache-Control").orEmpty(), wait)
            }
        })
    }

    fun cancel(id: Long) {
        running.remove(id)?.cancel()
    }

    fun close() = running.values.forEach(Call::cancel)

    private companion object {
        val NOTHING = ByteArray(0)
    }
}
