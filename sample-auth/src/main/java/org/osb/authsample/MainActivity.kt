package org.osb.authsample

import android.content.ClipData
import android.content.ClipboardManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Base64
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import net.openid.appauth.AuthorizationException
import net.openid.appauth.AuthorizationRequest
import net.openid.appauth.AuthorizationResponse
import net.openid.appauth.AuthorizationService
import net.openid.appauth.AuthorizationServiceConfiguration
import net.openid.appauth.ResponseTypeValues
import net.openid.appauth.browser.BrowserSelector
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * One question: does "Sign in with Google" through the system browser (AppAuth, code + PKCE)
 * complete on a phone without Google Play services?
 *
 * Every step is written to an on-screen log. Tokens are never shown or stored.
 */
class MainActivity : ComponentActivity() {

    private lateinit var authService: AuthorizationService
    private lateinit var logView: TextView
    private val logText = StringBuilder()
    private val clock = SimpleDateFormat("HH:mm:ss", Locale.US)

    private val launcher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val data = result.data
        if (data == null) {
            log("Browser closed without a result (resultCode=${result.resultCode})")
            return@registerForActivityResult
        }
        val response = AuthorizationResponse.fromIntent(data)
        val error = AuthorizationException.fromIntent(data)
        when {
            error != null -> log("Authorization error: code=${error.code} type=${error.type} ${error.errorDescription ?: ""}")
            response != null -> {
                log("Authorization code received (browser returned to the app)")
                exchange(response)
            }
            else -> log("Result had neither a response nor an error")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        authService = AuthorizationService(this)

        val signIn = Button(this).apply {
            text = "Sign in with Google (browser)"
            setOnClickListener { startSignIn() }
        }
        val copy = Button(this).apply {
            text = "Copy log"
            setOnClickListener {
                val cm = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("osb-auth-sample-log", logText.toString()))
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
            addView(signIn)
            addView(copy)
            addView(logView)
        }
        setContentView(ScrollView(this).apply { addView(root) })

        describeEnvironment()
    }

    override fun onDestroy() {
        authService.dispose()
        super.onDestroy()
    }

    private fun describeEnvironment() {
        log("Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        log("Google Play services installed: ${isInstalled("com.google.android.gms")}")
        log("Play Store installed: ${isInstalled("com.android.vending")}")
        val browsers = BrowserSelector.getAllBrowsers(this)
        log("Browsers: " + if (browsers.isEmpty()) "none" else browsers.joinToString { it.packageName + if (it.useCustomTab) "(custom tabs)" else "" })
        log(
            if (BuildConfig.GOOGLE_CLIENT_ID.isEmpty()) "Client ID: NOT configured in this build"
            else "Client ID configured; redirect scheme: ${BuildConfig.REDIRECT_SCHEME}",
        )
    }

    private fun isInstalled(pkg: String): Boolean =
        try {
            packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }

    private fun startSignIn() {
        if (BuildConfig.GOOGLE_CLIENT_ID.isEmpty()) {
            log("Build has no Google client ID; run the workflow with one")
            return
        }
        log("Fetching Google's discovery document")
        AuthorizationServiceConfiguration.fetchFromIssuer(Uri.parse("https://accounts.google.com")) { config, ex ->
            if (config == null) {
                log("Discovery failed: ${ex?.errorDescription ?: ex}")
                return@fetchFromIssuer
            }
            log("Discovery OK")
            val request = AuthorizationRequest.Builder(
                config,
                BuildConfig.GOOGLE_CLIENT_ID,
                ResponseTypeValues.CODE,
                Uri.parse("${BuildConfig.REDIRECT_SCHEME}:/oauth2redirect"),
            ).setScopes("openid", "email", "profile").build()
            log("Opening the browser")
            launcher.launch(authService.getAuthorizationRequestIntent(request))
        }
    }

    private fun exchange(response: AuthorizationResponse) {
        log("Exchanging the code for tokens")
        authService.performTokenRequest(response.createTokenExchangeRequest()) { tokenResponse, ex ->
            if (tokenResponse == null) {
                log("Token exchange failed: ${ex?.errorDescription ?: ex}")
                return@performTokenRequest
            }
            log("Token exchange OK (access token present: ${tokenResponse.accessToken != null})")
            val idToken = tokenResponse.idToken
            if (idToken == null) {
                log("No ID token in the response")
                return@performTokenRequest
            }
            try {
                val claims = JSONObject(String(Base64.decode(idToken.split(".")[1], Base64.URL_SAFE), Charsets.UTF_8))
                log("ID token iss=${claims.optString("iss")}")
                log("ID token aud matches the client ID: ${claims.optString("aud") == BuildConfig.GOOGLE_CLIENT_ID}")
                log("ID token exp=${Date(claims.optLong("exp") * 1000)}")
                log("Email (masked): ${mask(claims.optString("email"))}")
                log("RESULT: sign-in completed without Google Play services")
            } catch (e: Exception) {
                log("Could not read the ID token: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun mask(email: String): String {
        val at = email.indexOf('@')
        return if (at <= 0) "(none)" else email.first() + "***" + email.substring(at)
    }

    private fun log(message: String) {
        val line = "${clock.format(Date())}  $message"
        logText.appendLine(line)
        runOnUiThread { logView.text = logText.toString() }
    }
}
