package io.github.treefinderer.weather.data

import io.ktor.client.HttpClient
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/** The real engine for writes, against a server on this computer: whatever happens, a request is sent once. */
class WriteEngineTest {
    /** Reads whole requests and answers each with [answer], or hangs up. Returns how many arrived. */
    private fun requestsFor(posts: Int, answer: (Int) -> String?): Int {
        val arrived = AtomicInteger()
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { server ->
            thread(isDaemon = true) {
                while (true) {
                    val socket = runCatching { server.accept() }.getOrNull() ?: break
                    thread(isDaemon = true) {
                        runCatching {
                            socket.use {
                                val input = it.getInputStream().bufferedReader()
                                while (true) {
                                    val headers = generateSequence { input.readLine() }.takeWhile { line -> line.isNotEmpty() }.toList()
                                    if (headers.isEmpty()) break
                                    val length = headers.first { line -> line.startsWith("Content-Length", ignoreCase = true) }.substringAfter(':').trim().toInt()
                                    repeat(length) { input.read() }
                                    val reply = answer(arrived.incrementAndGet()) ?: break
                                    it.getOutputStream().apply { write(reply.toByteArray()); flush() }
                                }
                            }
                        }
                    }
                }
            }
            val http = HttpClient(writeEngine()) { expectSuccess = false }
            http.use { runBlocking { repeat(posts) { _ -> runCatching { http.post("http://127.0.0.1:${server.localPort}/") { setBody("body") } } } } }
            Thread.sleep(200)
        }
        return arrived.get()
    }

    private fun reply(status: String, vararg headers: String) =
        (listOf("HTTP/1.1 $status", "Content-Length: 0") + headers).joinToString("\r\n", postfix = "\r\n\r\n")

    @Test
    fun `a connection that breaks after sending`() = assertEquals(1, requestsFor(1) { null })

    @Test
    fun `a kept connection that breaks`() = assertEquals(2, requestsFor(2) { if (it == 1) reply("200 OK") else null })

    @Test
    fun `replies that ask for another try`() {
        assertEquals(1, requestsFor(1) { reply("503 Service Unavailable", "Retry-After: 0") })
        assertEquals(1, requestsFor(1) { reply("408 Request Timeout") })
        assertEquals(1, requestsFor(1) { reply("307 Temporary Redirect", "Location: /again") })
    }

    @Test
    fun `an ordinary reply arrives`() = assertTrue(requestsFor(3) { reply("200 OK") } == 3)
}
