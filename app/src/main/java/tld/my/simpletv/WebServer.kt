package tld.my.simpletv

// A small HTTP server for the page a phone opens (Settings → Home screen → Set up from a phone), a port of Simple LG launcher's
// src/sys/web_server.cpp. Plain HTTP on the home network: a TV box has no certificate a browser would trust. It answers private
// addresses only, and only when it is asked for by its address in numbers, so a web site cannot reach it through a name of its own
// that leads here (DNS rebinding) nor post to it. It runs only while that screen is open.

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class WebRequest(val method: String, val path: String, val query: Map<String, String>, val headers: Map<String, String>, val body: ByteArray = ByteArray(0)) {
    val text get() = String(body, Charsets.UTF_8)
}

/** `keep`: the browser may keep it (its address changes with it). */
class WebResponse(val status: Int = 200, val type: String = "application/json", val body: ByteArray = ByteArray(0), val keep: Boolean = false)

fun reply(status: Int, json: String) = WebResponse(status, "application/json", json.toByteArray())

class WebServer(private val handler: (WebRequest) -> WebResponse) {
    private var socket: ServerSocket? = null
    private val connections = AtomicInteger(0)

    /** Listens on the first free port of `from` … `from` + 9. The port, or 0 when none could be had. */
    fun start(from: Int): Int {
        for (port in from until from + 10) {
            val s = ServerSocket()
            try { s.reuseAddress = true; s.bind(InetSocketAddress(port), 16) } catch (_: Exception) { runCatching { s.close() }; continue }
            socket = s
            thread(name = "phone-page", isDaemon = true) {
                while (!s.isClosed) {
                    val c = try { s.accept() } catch (_: Exception) { continue }
                    if (!privateAddress(c.inetAddress) || connections.get() >= MAX_CONNECTIONS) { runCatching { c.close() }; continue }
                    connections.incrementAndGet()
                    thread(name = "phone-request", isDaemon = true) { try { c.use(::serve) } catch (_: Exception) {} finally { connections.decrementAndGet() } }
                }
            }
            return port
        }
        return 0
    }

    fun stop() { runCatching { socket?.close() }; socket = null }

    private fun serve(c: Socket) {
        c.soTimeout = HEAD_MS
        val input = c.getInputStream().buffered()
        val request = parse(readHead(input) ?: return)
        when {
            request == null -> answer(c, WebResponse(400, "text/plain"))
            !sameSite(request) -> answer(c, WebResponse(403, "text/plain"))
            else -> {
                val length = request.headers["content-length"]?.let { it.toLongOrNull() ?: -1 } ?: 0
                if (length !in 0..MAX_BODY || "transfer-encoding" in request.headers) { answer(c, WebResponse(413, "text/plain")); return }
                val body = ByteArray(length.toInt())
                var at = 0
                val until = System.currentTimeMillis() + BODY_MS
                while (at < body.size) { val n = input.read(body, at, body.size - at); if (n < 0 || System.currentTimeMillis() > until) return; at += n }
                answer(c, handler(WebRequest(request.method, request.path, request.query, request.headers, body)))
            }
        }
    }

    private fun readHead(input: InputStream): String? {
        val head = ByteArrayOutputStream()
        val until = System.currentTimeMillis() + HEAD_MS
        var ends = 0
        while (ends < 4) {
            val b = input.read()
            if (b < 0 || head.size() > MAX_HEAD || System.currentTimeMillis() > until) return null
            head.write(b)
            ends = if (b == (if (ends % 2 == 0) 13 else 10)) ends + 1 else if (b == 13) 1 else 0
        }
        return String(head.toByteArray(), Charsets.UTF_8).trimEnd('\r', '\n')
    }

    private fun answer(c: Socket, r: WebResponse) {
        val reason = when (r.status) { 200 -> "OK"; 204 -> "No Content"; 400 -> "Bad Request"; 403 -> "Forbidden"; 404 -> "Not Found"; 413 -> "Payload Too Large"; else -> "Error" }
        val head = "HTTP/1.1 ${r.status} $reason\r\nContent-Type: ${r.type}\r\nContent-Length: ${r.body.size}\r\nCache-Control: ${if (r.keep) "private, max-age=86400" else "no-store"}" +
            "\r\nConnection: close\r\nX-Content-Type-Options: nosniff\r\nX-Frame-Options: DENY\r\nReferrer-Policy: no-referrer\r\n\r\n"
        c.getOutputStream().run { write(head.toByteArray()); write(r.body); flush() }
        runCatching { c.shutdownOutput() }
    }

    companion object {
        private const val MAX_HEAD = 16 * 1024
        private const val MAX_BODY = 12L * 1024 * 1024
        private const val MAX_CONNECTIONS = 12
        private const val HEAD_MS = 10_000
        private const val BODY_MS = 90_000L

        fun privateAddress(a: InetAddress) = a.isLoopbackAddress || a.isSiteLocalAddress || a.isLinkLocalAddress

        private fun decode(s: String) = runCatching { java.net.URLDecoder.decode(s, "UTF-8") }.getOrDefault("")

        /** The request in its head (without the blank line after it); null when it is not one. */
        fun parse(head: String): WebRequest? {
            val lines = head.split("\r\n")
            val first = lines[0].split(' ')
            if (first.size != 3 || !first[2].startsWith("HTTP/1.") || (first[0] != "GET" && first[0] != "POST") || !first[1].startsWith("/")) return null
            val query = first[1].substringAfter('?', "").split('&').filter { it.isNotEmpty() }.associate { decode(it.substringBefore('=')) to decode(it.substringAfter('=', "")) }
            val headers = lines.drop(1).filter { ':' in it }.associate { it.substringBefore(':').trim().lowercase() to it.substringAfter(':').trim() }
            return WebRequest(first[0], decode(first[1].substringBefore('?')), query, headers)
        }

        private val NUMBERS = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

        /** May this be answered? Host an address in numbers, and Origin (when there is one) the same page. */
        fun sameSite(r: WebRequest): Boolean {
            val host = r.headers["host"] ?: return false
            val origin = r.headers["origin"]
            return NUMBERS.matches(host.substringBefore(':')) && (origin == null || origin == "http://$host")
        }

        /** The box's address in the home network ("192.168.1.20"), the cable before Wi-Fi; null when it is in none. */
        fun localAddress(): String? = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence()
                .filter { it.isUp && !it.isLoopback && !it.name.startsWith("p2p") && !it.name.startsWith("tun") }
                .sortedBy { if (it.name.startsWith("eth")) 0 else if (it.name.startsWith("wlan")) 1 else 2 }
                .flatMap { it.inetAddresses.asSequence() }.firstOrNull { it is Inet4Address && it.isSiteLocalAddress }?.hostAddress
        }.getOrNull()
    }
}
