package org.osb.authsample

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Return-path lab: can the system browser hand control back to an app on a phone without
 * Google Play services? Two checks, no account and no server of anyone else:
 *
 *  1. Loopback redirect (RFC 8252): the browser calls http://127.0.0.1:PORT/... and the app,
 *     listening there, receives the request. This is how many OIDC providers expect native apps.
 *  2. Custom-scheme return: the browser is redirected to osbauth://cb and Android opens the app.
 *
 * Every step is written to the on-screen log. Nothing leaves the device.
 */
class MainActivity : ComponentActivity() {

    private lateinit var logView: TextView
    private val logText = StringBuilder()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    @Volatile private var server: ServerSocket? = null
    @Volatile private var schemeReturned = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val test1 = Button(this).apply {
            text = "Test 1: loopback redirect"
            setOnClickListener { runLoopbackTest() }
        }
        val test2 = Button(this).apply {
            text = "Test 2: custom-scheme return"
            setOnClickListener { runSchemeTest() }
        }
        val copy = Button(this).apply {
            text = "Copy log"
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("osb-return-lab-log", synchronized(logText) { logText.toString() }))
            }
        }
        logView = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            textSize = 12f
            setTextIsSelectable(true)
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 140, 32, 48)
            addView(test1)
            addView(test2)
            addView(copy)
            addView(logView)
        }
        setContentView(ScrollView(this).apply { addView(root) })

        describeEnvironment()
        handleReturn(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleReturn(intent)
    }

    override fun onDestroy() {
        try {
            server?.close()
        } catch (_: Exception) {
            // nothing to do
        }
        super.onDestroy()
    }

    private fun describeEnvironment() {
        log("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        log("Google Play services installed: ${isInstalled("com.google.android.gms")}")
        log("Play Store installed: ${isInstalled("com.android.vending")}")
        val probe = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).addCategory(Intent.CATEGORY_BROWSABLE)
        @Suppress("DEPRECATION")
        val browsers = packageManager.queryIntentActivities(probe, 0).map { it.activityInfo.packageName }.distinct()
        log("Browsers: " + if (browsers.isEmpty()) "none" else browsers.joinToString())
    }

    private fun isInstalled(pkg: String): Boolean =
        try {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }

    // ---- Test 1 -------------------------------------------------------------------------

    private fun runLoopbackTest() {
        val port = try {
            ensureServer()
        } catch (e: Exception) {
            log("Test 1: cannot open a loopback socket: ${e.javaClass.simpleName}")
            return
        }
        log("Test 1: listening on 127.0.0.1:$port, opening the browser")
        openBrowser("http://127.0.0.1:$port/loopback?state=test")
    }

    // ---- Test 2 -------------------------------------------------------------------------

    private fun runSchemeTest() {
        val port = try {
            ensureServer()
        } catch (e: Exception) {
            log("Test 2: cannot open a loopback socket: ${e.javaClass.simpleName}")
            return
        }
        schemeReturned = false
        log("Test 2: asking the browser to be redirected to osbauth://cb")
        openBrowser("http://127.0.0.1:$port/to-scheme")
        logView.postDelayed({
            if (!schemeReturned) log("Test 2: no return to the app after 10 s")
        }, 10_000)
    }

    private fun handleReturn(i: Intent?) {
        val data = i?.data ?: return
        if (data.scheme != "osbauth") return
        schemeReturned = true
        log("RESULT 2: the browser returned to the app through the custom scheme (host=${data.host}, query keys=${data.queryParameterNames})")
    }

    // ---- Loopback server ----------------------------------------------------------------

    private fun ensureServer(): Int {
        server?.let { if (!it.isClosed) return it.localPort }
        val s = ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))
        server = s
        Thread { acceptLoop(s) }.apply {
            isDaemon = true
            start()
        }
        return s.localPort
    }

    private fun acceptLoop(s: ServerSocket) {
        try {
            while (!s.isClosed) {
                val client = s.accept()
                try {
                    handle(client)
                } catch (_: Exception) {
                    // one broken request must not stop the server
                }
            }
        } catch (_: Exception) {
            // socket closed
        }
    }

    private fun handle(client: Socket) {
        client.use {
            it.soTimeout = 5000
            val reader = BufferedReader(InputStreamReader(it.getInputStream(), Charsets.ISO_8859_1))
            val first = reader.readLine() ?: return
            while (true) {
                val line = reader.readLine() ?: break
                if (line.isEmpty()) break
            }
            val path = first.split(" ").getOrNull(1) ?: "/"
            val out = it.getOutputStream()
            when {
                path.startsWith("/loopback") -> {
                    log("RESULT 1: the browser reached the app's loopback server (path=$path)")
                    respond(out, 200, "OSB loopback OK. You can return to the app.")
                }
                path.startsWith("/to-scheme") -> {
                    log("Test 2: browser asked for /to-scheme, answering with a redirect")
                    redirect(out, "osbauth://cb?ok=1")
                }
                else -> respond(out, 404, "not found")
            }
        }
    }

    private fun respond(out: OutputStream, code: Int, body: String) {
        val bytes = "<html><head><meta charset=\"utf-8\"></head><body><h3>$body</h3></body></html>".toByteArray(Charsets.UTF_8)
        val head = "HTTP/1.1 $code Status\r\nContent-Type: text/html; charset=utf-8\r\n" +
            "Content-Length: ${bytes.size}\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(bytes)
        out.flush()
    }

    private fun redirect(out: OutputStream, location: String) {
        val head = "HTTP/1.1 302 Found\r\nLocation: $location\r\nContent-Length: 0\r\nConnection: close\r\n\r\n"
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.flush()
    }

    // ---- Helpers ------------------------------------------------------------------------

    private fun openBrowser(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addCategory(Intent.CATEGORY_BROWSABLE))
        } catch (_: ActivityNotFoundException) {
            log("No browser could open the address")
        }
    }

    private fun log(message: String) {
        val line = "${clock.format(Date())}  $message"
        val text = synchronized(logText) {
            logText.appendLine(line)
            logText.toString()
        }
        runOnUiThread { logView.text = text }
    }
}
