package dev.msritian.geckolab

import android.app.Activity
import android.os.Bundle
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import org.mozilla.geckoview.*
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

class ProbeActivity : Activity() {
    private val runtime by lazy { GeckoRuntime.getDefault(applicationContext) }

    private val session = GeckoSession()
    private lateinit var status: TextView
    private var server: ServerSocket? = null

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        status = TextView(this).apply {
            setPadding(44, 140, 44, 44)
            textSize = 20f
            text = "Starting GeckoView…"
        }
        val view = GeckoView(this)
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(status)
            addView(view, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        session.open(runtime)
        view.setSession(session)
        runtime.webExtensionController.ensureBuiltIn(
            "resource://android/assets/probe/", "fixture@msritian.invalid"
        ).accept({ extension ->
            if (!isDestroyed && extension != null) startFixture(extension)
        }, { status.text = "FAIL · Extension installation" })
    }

    private fun startFixture(extension: WebExtension) {
        val socket = ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))
        server = socket
        val url = "http://127.0.0.1:${socket.localPort}/fixture"
        val delegate = object : WebExtension.MessageDelegate {
            override fun onMessage(
                nativeApp: String, message: Any, sender: WebExtension.MessageSender
            ): GeckoResult<Any>? {
                val marks = (message as? JSONObject)?.optString("marks")
                status.text = if (sender.url == url && sender.isTopLevel &&
                    marks == "[0,null,28.5]") {
                    "PASS · Kotlin received 0, pending and 28.5"
                } else "FAIL · Unexpected source or marks"
                return null
            }
        }
        session.webExtensionController.setMessageDelegate(extension, delegate, "fixture")
        status.text = "Waiting for fixture marks…"
        status.postDelayed({
            if (status.text == "Waiting for fixture marks…") status.text = "FAIL · No native message"
        }, 20000)
        thread {
            try {
                socket.use {
                    it.soTimeout = 15000
                    it.accept().use { client ->
                        client.soTimeout = 3000
                        val input = client.getInputStream().bufferedReader()
                        require(input.readLine() == "GET /fixture HTTP/1.1")
                        while (!input.readLine().isNullOrEmpty()) continue
                        val html = assets.open("fixture.html").bufferedReader().use { reader -> reader.readText() }
                        client.getOutputStream().write(
                            ("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Cache-Control: no-store\r\nConnection: close\r\n\r\n$html").toByteArray()
                        )
                    }
                }
            } catch (_: Exception) {
                runOnUiThread { status.text = "FAIL · Local fixture unavailable" }
            }
        }
        session.loadUri(url)
    }

    override fun onDestroy() {
        server?.close()
        session.close()
        super.onDestroy()
    }
}
