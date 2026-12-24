package app.focustasks.testing

import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.concurrent.thread

class FakeRequest(val path: String, val headers: Map<String, String>) {
    /** Header names are not case sensitive. */
    fun header(name: String): String? = headers[name.lowercase()]
}

class FakeResponse(
    val code: Int = 200,
    val body: ByteArray = ByteArray(0),
    val headers: Map<String, String> = emptyMap(),
    /** Send only this many body bytes, then drop the connection. */
    val cutAfter: Int? = null,
    /** Wait before answering. */
    val delayMillis: Long = 0,
    /** Wait in the middle of the body. */
    val stallMillis: Long = 0,
) {
    constructor(text: String, code: Int = 200, headers: Map<String, String> = emptyMap()) :
        this(code, text.encodeToByteArray(), headers)
}

/** A very small HTTP server on 127.0.0.1 for tests. */
class FakeHttpServer(port: Int = 0, private val handle: (FakeRequest) -> FakeResponse) : AutoCloseable {
    private val socket = ServerSocket().apply {
        reuseAddress = true
        bind(InetSocketAddress(InetAddress.getByName("127.0.0.1"), port))
    }
    val url = "http://127.0.0.1:${socket.localPort}"
    val requests = CopyOnWriteArrayList<FakeRequest>()

    private val acceptor = thread(isDaemon = true) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: java.io.IOException) {
                break
            }
            thread(isDaemon = true) { runCatching { client.use(::serve) } }
        }
    }

    private fun serve(client: Socket) {
        val reader = client.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val path = reader.readLine()?.split(' ')?.getOrNull(1) ?: return
        val headers = generateSequence { reader.readLine()?.takeIf { it.isNotEmpty() } }
            .associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
        val request = FakeRequest(path, headers)
        requests += request
        val response = handle(request)
        if (response.delayMillis > 0) Thread.sleep(response.delayMillis)
        val head = buildString {
            append("HTTP/1.1 ${response.code} Test\r\n")
            response.headers.forEach { (name, value) -> append("$name: $value\r\n") }
            append("Content-Length: ${response.body.size}\r\nConnection: close\r\n\r\n")
        }
        val out = client.getOutputStream()
        out.write(head.encodeToByteArray())
        val length = response.cutAfter ?: response.body.size
        val first = if (response.stallMillis > 0) length / 2 else length
        out.write(response.body, 0, first)
        out.flush()
        if (response.stallMillis > 0) {
            Thread.sleep(response.stallMillis)
            out.write(response.body, first, length - first)
            out.flush()
        }
    }

    override fun close() {
        socket.close()
        acceptor.join(1_000)
    }
}

/** The answer of GitHub's "latest release" endpoint, with both assets served below [base]. */
fun releaseJson(
    version: String,
    base: String,
    size: Int,
    notes: String = "### Added\n\n- A **shiny** thing",
    extra: String = "",
): String {
    val name = "focus-tasks-$version.apk"
    val body = notes.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n")
    return """{"tag_name":"v$version","body":"$body",$extra"assets":[
        {"name":"$name","browser_download_url":"$base/download/$name","size":$size},
        {"name":"$name.sha256","browser_download_url":"$base/download/$name.sha256","size":90}]}"""
}
