package dev.msritian.geckocourse

import android.content.res.AssetManager
import dev.msritian.geckocourse.PrivateCoursePolicy.SyntheticFixture
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.time.LocalDate
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

/**
 * Ephemeral 127.0.0.1 loopback HTTP/1.1 fixture server for isolated synthetic testing.
 */
class SyntheticFixtureServer(
    private val assets: AssetManager,
    private val fixture: SyntheticFixture,
    private val probeBlockedFrame: Boolean = false,
    private val onServerError: () -> Unit,
) {
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var closing = false

    private val recordedPaths = Collections.synchronizedList(mutableListOf<String>())
    private val handledCount = AtomicInteger(0)
    private val connectionCount = AtomicInteger(0)

    val requestedPaths: List<String>
        get() = synchronized(recordedPaths) { recordedPaths.toList() }

    fun start(): String {
        val socket = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        serverSocket = socket
        closing = false
        val dashboardUrl = "http://127.0.0.1:${socket.localPort}${PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH}"
        thread(name = "gecko-course-fixture") {
            try {
                socket.use { server ->
                    server.soTimeout = PrivateCoursePolicy.SOCKET_ACCEPT_TIMEOUT_MS
                    while (!closing &&
                        handledCount.get() < MAX_REQUESTS &&
                        connectionCount.get() < MAX_CONNECTIONS
                    ) {
                        val client = try {
                            server.accept()
                        } catch (_: SocketTimeoutException) {
                            continue
                        } catch (_: SocketException) {
                            break
                        }
                        if (connectionCount.incrementAndGet() > MAX_CONNECTIONS) {
                            runCatching { client.close() }
                            break
                        }
                        thread(name = "gecko-course-fixture-client") {
                            handleClient(client)
                        }
                    }
                }
            } catch (_: Exception) {
                if (!closing) {
                    onServerError()
                }
            } finally {
                close()
            }
        }
        return dashboardUrl
    }

    private fun handleClient(client: Socket) {
        try {
            client.use { conn ->
                conn.soTimeout = PrivateCoursePolicy.SOCKET_CLIENT_READ_TIMEOUT_MS
                val reader = BufferedReader(
                    InputStreamReader(conn.getInputStream(), Charsets.US_ASCII),
                )
                val requestLine = readBoundedLine(reader) ?: return
                if (!PrivateCoursePolicy.isAllowedHttpRequestLine(requestLine)) {
                    val resp = PrivateCoursePolicy.buildHttpResponse(
                        statusLine = "HTTP/1.1 404 Not Found",
                        contentType = "text/plain; charset=utf-8",
                        body = ByteArray(0),
                    )
                    conn.getOutputStream().apply { write(resp); flush() }
                    return
                }
                var headerLines = 0
                while (true) {
                    val line = readBoundedLine(reader) ?: break
                    if (line.isEmpty()) break
                    headerLines++
                    require(headerLines <= PrivateCoursePolicy.MAX_HTTP_HEADER_LINES)
                }
                val path = requestLine.split(' ')[1]
                if (path != "/favicon.ico") {
                    handledCount.incrementAndGet()
                    recordedPaths.add(path)
                }
                val response = try {
                    buildResponseForPath(path)
                } catch (_: Exception) {
                    if (!closing) {
                        onServerError()
                    }
                    return
                }
                conn.getOutputStream().apply {
                    write(response)
                    flush()
                }
            }
        } catch (_: Exception) {
            // Speculative/idle client disconnects or timeouts must not tear down the server.
        }
    }

    private fun buildResponseForPath(path: String): ByteArray {
        if (path == "/favicon.ico") {
            return PrivateCoursePolicy.buildHttpResponse(
                statusLine = "HTTP/1.1 404 Not Found",
                contentType = "text/plain; charset=utf-8",
                body = ByteArray(0),
            )
        }
        if (fixture == SyntheticFixture.DENIED && path == PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH) {
            return PrivateCoursePolicy.buildHttpResponse(
                statusLine = "HTTP/1.1 403 Forbidden",
                contentType = "text/html; charset=utf-8",
                body = "<!doctype html><p>403 Forbidden · Synthetic access denial</p>".toByteArray(Charsets.UTF_8),
            )
        }
        // An expired login can return a challenge page with HTTP 200 halfway through a batch.
        if (fixture == SyntheticFixture.SEMESTER_EXPIRED &&
            path == PrivateCoursePolicy.SYNTHETIC_CSL302_MARKS_PATH
        ) {
            return PrivateCoursePolicy.buildHttpResponse(
                statusLine = "HTTP/1.1 200 OK",
                contentType = "text/html; charset=utf-8",
                body = "<!doctype html><p>Session expired. Sign in again.</p>".toByteArray(),
            )
        }
        if (fixture == SyntheticFixture.SEMESTER_LATE_DENIED &&
            path == PrivateCoursePolicy.SYNTHETIC_CSL302_MARKS_PATH
        ) {
            return PrivateCoursePolicy.buildHttpResponse(
                statusLine = "HTTP/1.1 403 Forbidden",
                contentType = "text/html; charset=utf-8",
                body = "<!doctype html><p>403 Forbidden · Synthetic late access denial</p>".toByteArray(Charsets.UTF_8),
            )
        }
        if (fixture == SyntheticFixture.SEMESTER_CANCEL &&
            path == PrivateCoursePolicy.SYNTHETIC_CSL302_ATTENDANCE_PATH
        ) {
            repeat(80) {
                if (closing) return@repeat
                Thread.sleep(50)
            }
        }
        val assetPath = resolveAssetPath(path) ?: return PrivateCoursePolicy.buildHttpResponse(
            statusLine = "HTTP/1.1 404 Not Found",
            contentType = "text/plain; charset=utf-8",
            body = ByteArray(0),
        )
        var html = assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }
        val frameProbe = probeBlockedFrame && path == PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH
        if (frameProbe) html += """<iframe hidden src="/cs301-marks"></iframe>"""
        if (fixture == SyntheticFixture.FUTURE && path == PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH) {
            val futureDate = LocalDate.now().plusDays(3).toString()
            html = html.replace("{{FUTURE_DATE}}", futureDate)
        } else if (fixture == SyntheticFixture.SEMESTER_FUTURE) {
            if (path == PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH) {
                html = html.replace("{{FUTURE_DATE}}", LocalDate.now().plusDays(3).toString())
            } else if (path == PrivateCoursePolicy.SYNTHETIC_CSL302_ATTENDANCE_PATH) {
                html = html.replace("{{FUTURE_DATE}}", LocalDate.now().plusDays(4).toString())
            }
        }
        return PrivateCoursePolicy.buildHttpResponse(
            statusLine = "HTTP/1.1 200 OK",
            contentType = "text/html; charset=utf-8",
            body = html.toByteArray(Charsets.UTF_8),
            frameProbe = frameProbe,
        )
    }

    private fun resolveAssetPath(path: String): String? = when (path) {
        PrivateCoursePolicy.SYNTHETIC_DASHBOARD_PATH -> when (fixture) {
            SyntheticFixture.CORRECTION -> "synthetic/correction/dashboard.html"
            SyntheticFixture.SEMESTER_STANDARD,
            SyntheticFixture.SEMESTER_EXPIRED,
            SyntheticFixture.SEMESTER_LATE_DENIED,
            SyntheticFixture.SEMESTER_FUTURE,
            SyntheticFixture.SEMESTER_CANCEL -> "synthetic/semester/dashboard.html"
            SyntheticFixture.SEMESTER_CORRECTION -> "synthetic/semester/dashboard-correction.html"
            SyntheticFixture.SEMESTER_PARTIAL -> "synthetic/semester/dashboard-partial.html"
            SyntheticFixture.SEMESTER_MISSING_COURSE -> "synthetic/semester/dashboard-missing-course.html"
            SyntheticFixture.SEMESTER_INCOMPLETE_ROSTER -> "synthetic/semester/dashboard-incomplete.html"
            SyntheticFixture.SEMESTER_DUPLICATE_ROSTER -> "synthetic/semester/dashboard-duplicate.html"
            else -> "synthetic/standard/dashboard.html"
        }

        PrivateCoursePolicy.SYNTHETIC_ATTENDANCE_PATH -> when (fixture) {
            SyntheticFixture.CORRECTION,
            SyntheticFixture.SEMESTER_CORRECTION,
            SyntheticFixture.SEMESTER_PARTIAL,
            SyntheticFixture.SEMESTER_MISSING_COURSE -> "synthetic/correction/cs301-attendance.html"
            SyntheticFixture.PARTIAL -> "synthetic/partial/cs301-attendance.html"
            SyntheticFixture.FUTURE,
            SyntheticFixture.SEMESTER_FUTURE -> "synthetic/future/cs301-attendance.html"
            else -> "synthetic/standard/cs301-attendance.html"
        }

        PrivateCoursePolicy.SYNTHETIC_MARKS_PATH -> when (fixture) {
            SyntheticFixture.CORRECTION,
            SyntheticFixture.SEMESTER_CORRECTION,
            SyntheticFixture.SEMESTER_PARTIAL,
            SyntheticFixture.SEMESTER_MISSING_COURSE -> "synthetic/correction/cs301-marks.html"
            SyntheticFixture.MALFORMED -> "synthetic/malformed/cs301-marks.html"
            SyntheticFixture.PARTIAL -> "synthetic/partial/cs301-marks.html"
            else -> "synthetic/standard/cs301-marks.html"
        }

        PrivateCoursePolicy.SYNTHETIC_CSL302_ATTENDANCE_PATH -> when (fixture) {
            SyntheticFixture.SEMESTER_FUTURE -> "synthetic/semester/csl302-attendance-future.html"
            else -> "synthetic/semester/csl302-attendance.html"
        }

        PrivateCoursePolicy.SYNTHETIC_CSL302_MARKS_PATH -> "synthetic/semester/csl302-marks.html"

        PrivateCoursePolicy.SYNTHETIC_HS303_ATTENDANCE_PATH -> "synthetic/semester/hs303-attendance.html"

        PrivateCoursePolicy.SYNTHETIC_HS303_MARKS_PATH -> when (fixture) {
            SyntheticFixture.SEMESTER_PARTIAL -> "synthetic/semester/hs303-marks-partial.html"
            else -> "synthetic/semester/hs303-marks.html"
        }

        else -> null
    }

    private fun readBoundedLine(reader: BufferedReader): String? {
        val sb = StringBuilder()
        while (true) {
            val ch = reader.read()
            if (ch == -1) return if (sb.isEmpty()) null else sb.toString()
            if (ch == '\n'.code) {
                if (sb.isNotEmpty() && sb[sb.length - 1] == '\r') {
                    sb.deleteCharAt(sb.length - 1)
                }
                return sb.toString()
            }
            sb.append(ch.toChar())
            require(sb.length <= PrivateCoursePolicy.MAX_HTTP_HEADER_LINE_LENGTH)
        }
    }

    fun close() {
        closing = true
        val socket = serverSocket ?: return
        serverSocket = null
        runCatching { socket.close() }
    }

    companion object {
        private const val MAX_REQUESTS = 64
        private const val MAX_CONNECTIONS = 128
    }
}
