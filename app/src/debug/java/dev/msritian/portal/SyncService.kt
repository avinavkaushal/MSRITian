package dev.msritian.portal

import android.app.*
import android.content.Intent
import android.os.IBinder
import android.os.SystemClock
import dev.msritian.MainActivity
import dev.msritian.R
import dev.msritian.ui.DashboardModel
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import org.json.JSONObject
import java.net.*
import java.security.SecureRandom
import java.util.UUID

internal data class LinkState(val running: Boolean = false, val message: String = "",
    val ready: String? = null, val pending: String? = null)

internal object SyncLink {
    val state = MutableStateFlow(LinkState())
    const val PORT = 37851
    fun code() = SecureRandom().nextInt(100_000_000).toString().padStart(8,'0')
}

internal class SyncService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    @Volatile private var server: ServerSocket? = null
    private var work: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (work?.isActive == true) return START_NOT_STICKY
        val channel = "academic_sync"
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel,"Semester sync", NotificationManager.IMPORTANCE_LOW))
        val back = PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE)
        startForeground(74,Notification.Builder(this,channel)
            .setSmallIcon(R.drawable.ic_msritian).setContentTitle("MSRITian sync")
            .setContentText("Waiting for Firefox").setContentIntent(back).build())
        val setup = intent?.getStringExtra("setup")
        val semester = intent?.getIntExtra("semester",0) ?: 0
        val omit = intent?.getBooleanExtra("omit",false) == true
        work = scope.launch {
            try {
                serve(setup,semester,omit)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                SyncLink.state.value = LinkState(message="Could not start sync. Unlock your phone and try again.")
            } finally {
                server?.close()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private suspend fun serve(setup: String?, semester: Int, omit: Boolean) {
        val vault = SyncVault(this)
        val id = UUID.randomUUID().toString()
        val deadline = SystemClock.elapsedRealtime()+300_000L
        val socket = ServerSocket(SyncLink.PORT, 3, InetAddress.getByName("127.0.0.1"))
        server = socket
        socket.soTimeout = 1000
        SyncLink.state.value = LinkState(true,"Complete verification in Firefox",ready=id)
        var claimed = false
        var finished = false
        var attempts = 0
        while (currentCoroutineContext().isActive && !finished && SystemClock.elapsedRealtime()<deadline) {
            val connection = try { socket.accept() } catch (_: SocketTimeoutException) { continue }
            connection.use { client ->
                try {
                    client.soTimeout = 2500
                    val body = readLocalPost(client)
                    val request = PortalTransfer.open(body)
                    require(request.getString("id")==id)
                    val peer = request.getString("peer")
                    require(peer.matches(Regex("[A-Za-z0-9+/]{43}=")))
                    val answer = JSONObject().put("id",id)
                    when (request.getString("action")) {
                        "claim" -> {
                            require(!claimed)
                            if (!vault.paired) {
                                require(setup != null)
                                if (request.optString("setup") != setup) {
                                    attempts++
                                    if (attempts >= 3) {
                                        SyncLink.state.value = LinkState(message="Pairing stopped. Start a new sync.")
                                        finished = true
                                    }
                                    error("Pairing declined")
                                }
                                vault.pair(peer)
                            }
                            require(vault.matches(peer))
                            claimed = true
                            if (request.optBoolean("login")) answer.put("login",vault.login())
                        }
                        "save" -> {
                            require(claimed && vault.matches(peer))
                            val transfer = request.getString("transfer")
                            val preview = PortalTransfer.read(transfer)
                            val repo = DashboardModel.sharedRepository(application)
                            val existing = repo.courses("portal-$semester").first()
                            val same = semester in 1..12 && preview.suggestedSemester in setOf(semester,0) &&
                                existing.isNotEmpty() && existing.map { it.course.code }.toSet() ==
                                preview.courses.map { it.course.code }.toSet()
                            val saved = same && (omit || preview.excludedDates.isEmpty()) &&
                                runCatching { repo.savePortal(preview.batch(semester),preview.readAt) }.isSuccess
                            answer.put("saved",saved)
                            SyncLink.state.value = if (saved) LinkState(message="Synced ${preview.courses.size} courses")
                                else LinkState(message="Review your semester",pending=transfer)
                            finished = true
                        }
                        else -> error("Unknown action")
                    }
                    writeResponse(client,encryptForPeer(peer,answer))
                } catch (_: Exception) {
                    runCatching { writeResponse(client,"") }
                }
            }
        }
        if (!finished && currentCoroutineContext().isActive)
            SyncLink.state.value = LinkState(message="Sync expired. No records changed.")
    }

    override fun onDestroy() {
        scope.cancel()
        server?.close()
        if (SyncLink.state.value.running) SyncLink.state.value = LinkState()
        super.onDestroy()
    }
}

// The local endpoint accepts only length-delimited, already encrypted messages.
internal fun readLocalPost(client: Socket): String {
    require(client.inetAddress.isLoopbackAddress)
    val input = client.getInputStream().buffered()
    val headers = StringBuilder()
    while (!headers.endsWith("\r\n\r\n")) {
        val byte = input.read()
        require(byte in 1..127 && headers.length<8192)
        headers.append(byte.toChar())
    }
    val lines = headers.toString().split("\r\n")
    require(lines.first()=="POST /sync HTTP/1.1")
    fun header(key: String) = lines.single { it.startsWith("$key:",true) }.substringAfter(':').trim()
    require(header("Host")=="127.0.0.1:${SyncLink.PORT}")
    require(header("Content-Type")=="application/octet-stream")
    val length = header("Content-Length").toInt()
    require(length in 100..240000)
    return String(input.readNBytes(length).also { require(it.size==length) },Charsets.US_ASCII)
}

private fun writeResponse(client: Socket, data: String) {
    val status = if (data.isEmpty()) "400 Bad Request" else "200 OK"
    client.getOutputStream().write(("HTTP/1.1 $status\r\nConnection: close\r\nCache-Control: no-store\r\n" +
        "Content-Type: application/octet-stream\r\nContent-Length: ${data.length}\r\n\r\n$data").toByteArray())
}
