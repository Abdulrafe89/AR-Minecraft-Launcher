package com.abdulrafe89.arminecraftlauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import com.abdulrafe89.launcher.auth.MicrosoftDeviceFlow
import com.abdulrafe89.launcher.auth.MinecraftServicesAuth
import com.abdulrafe89.launcher.auth.SecureTokenStore
import com.abdulrafe89.launcher.versions.MinecraftVersion
import com.abdulrafe89.launcher.versions.MinecraftVersionCatalog
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val catalog = MinecraftVersionCatalog()
    private var versions: List<MinecraftVersion> = emptyList()
    private var selected: MinecraftVersion? = null
    private var snapshots = false
    private lateinit var versionText: TextView
    private lateinit var statusText: TextView
    private lateinit var accountText: TextView
    private lateinit var tokenStore: SecureTokenStore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Color.rgb(8, 14, 10)
        window.navigationBarColor = Color.rgb(8, 14, 10)
        tokenStore = SecureTokenStore(this)
        setContentView(screen())
        tokenStore.accountName()?.let { accountText.text = "Signed in · $it" }
        loadVersions()
    }

    private fun screen(): View {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(22), dp(20), dp(18))
            setBackgroundColor(Color.rgb(8, 14, 10))
        }
        val scroll = ScrollView(this)
        val body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(body)
        page.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        body.addView(text("AR MINECRAFT LAUNCHER", 12, GREEN, true))
        body.addView(text("A launcher of\nour own.", 32, WHITE, true), params(12))
        body.addView(text("An original Android project for Minecraft Java Edition.", 15, MUTED), params(8, 20))
        body.addView(card().apply {
            addView(text("VERSION LIBRARY", 11, GREEN, true))
            versionText = text("Loading Mojang metadata…", 19, WHITE, true)
            addView(versionText, params(12))
            statusText = text("Reading the official Java Edition version catalog.", 13, MUTED)
            addView(statusText, params(6))
            addView(button("Choose version") { chooseVersion() }, params(14))
            addView(button("Snapshots: off") { view ->
                snapshots = !snapshots
                (view as Button).text = "Snapshots: ${if (snapshots) "on" else "off"}"
                loadVersions()
            }, params(8))
        }, params(bottom = 14))
        body.addView(card().apply {
            addView(text("ACCOUNT", 11, GREEN, true))
            accountText = text("Not signed in", 18, WHITE, true)
            addView(accountText, params(12))
            addView(text("Microsoft device sign-in runs in your browser. Your password is never entered in this app.", 13, MUTED), params(6))
            addView(button("Sign in with Microsoft") { beginSignIn() }, params(14))
            addView(button("Sign out") { tokenStore.clear(); accountText.text = "Not signed in" }, params(8))
        }, params(bottom = 14))
        body.addView(card().apply {
            addView(text("GAME RUNTIME", 11, GREEN, true))
            addView(text("Launch engine not ready", 18, WHITE, true), params(12))
            addView(text("A compatible Android Java runtime and graphics engine still need to be developed. Play remains unavailable until they are validated.", 13, MUTED), params(6))
            val play = button("Play · unavailable") { }
            play.isEnabled = false
            addView(play, params(14))
        })
        body.addView(text("No game files are bundled. Minecraft ownership is required before downloading game assets.", 12, MUTED), params(18))
        return page
    }

    private fun loadVersions() {
        statusText.text = "Fetching official metadata…"
        worker.execute {
            try {
                val result = catalog.list(snapshots)
                ui.post {
                    versions = result
                    selected = selected ?: result.firstOrNull { it.type == "release" }
                    versionText.text = selected?.let { "${it.id} · ${it.type}" } ?: "No versions found"
                    statusText.text = "${result.size} versions listed from Mojang metadata."
                }
            } catch (e: Exception) {
                ui.post { statusText.text = "Could not load versions: ${e.message ?: "network error"}" }
            }
        }
    }

    private fun chooseVersion() {
        val choices = versions.take(120)
        if (choices.isEmpty()) { toast("Version list is still loading"); return }
        AlertDialog.Builder(this).setTitle("Minecraft version")
            .setItems(choices.map { "${it.id} · ${it.type}" }.toTypedArray()) { _, which ->
                val candidate = choices[which]
                worker.execute {
                    try {
                        catalog.verifyMetadata(candidate)
                        ui.post {
                            selected = candidate
                            versionText.text = "${candidate.id} · ${candidate.type}"
                            statusText.text = "Official version metadata downloaded and SHA-1 verified."
                        }
                    } catch (e: Exception) { ui.post { toast("Verification failed: ${e.message}") } }
                }
            }.setNegativeButton("Cancel", null).show()
    }


    private fun beginSignIn() {
        val clientId = BuildConfig.MICROSOFT_CLIENT_ID.trim()
        if (clientId.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("Microsoft app registration required")
                .setMessage("Add MICROSOFT_CLIENT_ID to untracked local.properties after configuring your own public-client device-code and Xbox Live app registration.")
                .setPositiveButton("OK", null).show()
            return
        }
        accountText.text = "Waiting for Microsoft…"
        worker.execute {
            try {
                val flow = MicrosoftDeviceFlow(clientId)
                val device = flow.requestCode()
                ui.post {
                    AlertDialog.Builder(this)
                        .setTitle("Approve sign-in with Microsoft")
                        .setMessage("Enter this code on Microsoft's page:\n\n${device.userCode}\n\nIt expires in about ${device.expiresIn / 60} minutes.")
                        .setPositiveButton("Open Microsoft") { _, _ -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(device.verificationUri))) }
                        .setNegativeButton("Continue", null).show()
                }
                val tokens = flow.poll(device)
                val account = MinecraftServicesAuth().signIn(tokens.accessToken)
                tokenStore.save(tokens, account)
                ui.post { accountText.text = "${account.username} · Java Edition owned" }
            } catch (error: Exception) {
                ui.post {
                    accountText.text = "Not signed in"
                    Toast.makeText(this, error.message ?: "Sign-in failed", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(18), dp(18), dp(18))
        background = rounded(Color.rgb(18, 29, 21), Color.rgb(41, 59, 45), 20)
    }
    private fun text(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun button(value: String, click: (View) -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; textSize = 14f; setTextColor(WHITE); minimumHeight = dp(48)
        background = rounded(Color.rgb(27, 44, 31), Color.rgb(66, 101, 74), 14)
        setOnClickListener(click)
    }
    private fun rounded(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill); setCornerRadius(dp(radius).toFloat()); setStroke(dp(1), stroke)
    }
    private fun params(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }
    companion object {
        private val GREEN = Color.rgb(112, 224, 139)
        private val WHITE = Color.rgb(239, 246, 240)
        private val MUTED = Color.rgb(162, 179, 166)
    }
}
