package com.abdulrafe89.arminecraftlauncher

import android.app.Activity
import android.app.ActivityManager
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import android.text.InputType
import com.abdulrafe89.launcher.auth.MicrosoftDeviceFlow
import com.abdulrafe89.launcher.auth.MinecraftServicesAuth
import com.abdulrafe89.launcher.auth.SecureTokenStore
import com.abdulrafe89.launcher.versions.MinecraftVersion
import com.abdulrafe89.launcher.versions.MinecraftVersionCatalog
import com.abdulrafe89.launcher.versions.MinecraftFilesInstaller
import com.abdulrafe89.launcher.runtime.AndroidJreInstaller
import android.os.Build
import java.io.File
import java.util.concurrent.Executors

class MainActivity : Activity() {
    private enum class Page(val label: String, val glyph: String) {
        HOME("Home", "⌂"), VERSIONS("Versions", "▦"), LIBRARY("Library", "▤"), SETTINGS("Settings", "⚙"), ACCOUNT("Account", "●")
    }
    private val worker = Executors.newSingleThreadExecutor()
    private val ui = Handler(Looper.getMainLooper())
    private val catalog = MinecraftVersionCatalog()
    private val jreInstaller by lazy { AndroidJreInstaller(File(filesDir, "runtimes"), Build.VERSION.SDK_INT, Build.SUPPORTED_ABIS.toList()) }
    private var runtimeBusy = false
    private var runtimeProgress = ""
    private var gameInstallBusy = false
    private var gameInstallProgress = ""
    private val prefs by lazy { getSharedPreferences("launcher-ui", MODE_PRIVATE) }
    private var page = Page.HOME
    private var versions: List<MinecraftVersion> = emptyList()
    private var selected: MinecraftVersion? = null
    private var snapshots = false
    private var libraryKind = "mods"
    private lateinit var statusText: TextView
    private lateinit var tokenStore: SecureTokenStore
    private val localAccounts by lazy { LocalAccountStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG
        window.decorView.systemUiVisibility = 0
        tokenStore = SecureTokenStore(this)
        selected = prefs.getString("selected-version", null)?.let { MinecraftVersion(it, "release", "", "") }
        render()
        loadVersions()
    }

    private fun render() {
        val shell = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
        }
        shell.addView(topBar(), LinearLayout.LayoutParams(-1, dp(64)))
        val scroll = ScrollView(this).apply { clipToPadding = false; isFillViewport = false }
        val body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), dp(24))
        }
        scroll.addView(body)
        shell.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        shell.addView(bottomBar(), LinearLayout.LayoutParams(-1, dp(68)))
        setContentView(shell)
        when (page) {
            Page.HOME -> home(body)
            Page.VERSIONS -> versionsPage(body)
            Page.LIBRARY -> libraryPage(body)
            Page.SETTINGS -> settingsPage(body)
            Page.ACCOUNT -> accountPage(body)
        }
    }

    private fun topBar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(dp(20), 0, dp(20), 0)
        setBackgroundColor(BG)
        addView(TextView(this@MainActivity).apply {
            text = "AR"; textSize = 20f; gravity = Gravity.CENTER
            setTextColor(BG); typeface = Typeface.DEFAULT_BOLD
            background = round(GREEN, GREEN, 12)
        }, LinearLayout.LayoutParams(dp(42), dp(42)))
        val title = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(12), 0, 0, 0)
            addView(label("AR MINECRAFT", 11, GREEN, true))
            addView(label("Launcher", 17, WHITE, true))
        }
        addView(title, LinearLayout.LayoutParams(0, -2, 1f))
        addView(label(when (activeAccountKind()) { "local" -> "OFFLINE"; "microsoft" -> "ONLINE"; else -> "GUEST" }, 10, MUTED, true))
    }

    private fun bottomBar() = LinearLayout(this).apply {
        gravity = Gravity.CENTER
        setPadding(dp(6), dp(5), dp(6), dp(5))
        background = round(PANEL, PANEL_STROKE, 18)
        Page.entries.forEach { target ->
            val active = target == page
            val item = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                isClickable = true; isFocusable = true
                addView(label(target.glyph, 19, if (active) GREEN else MUTED, true).apply { gravity = Gravity.CENTER })
                addView(label(target.label, 10, if (active) GREEN else MUTED, active).apply { gravity = Gravity.CENTER })
                setOnClickListener { page = target; render() }
            }
            addView(item, LinearLayout.LayoutParams(0, -1, 1f))
        }
    }

    private fun home(body: LinearLayout) {
        body.addView(label("YOUR JAVA WORLDS,", 27, WHITE, true))
        body.addView(label("ready when the engine is.", 22, GREEN, true), params(0, 8))
        body.addView(label("Standalone Android launcher · ARM64", 13, MUTED), params(0, 18))
        body.addCard {
            addView(label("SELECTED VERSION", 10, GREEN, true))
            addView(label(selected?.id ?: "Choose a release", 24, WHITE, true), params(10))
            addView(label(selected?.let { "${it.type.uppercase()} · Mojang metadata verified" } ?: "Select and verify from the official version manifest", 12, MUTED), params(5))
            addView(action("Manage versions", false) { page = Page.VERSIONS; render() }, params(14))
        }
        body.addCard(12) {
            addView(label("LAUNCH STATUS", 10, GREEN, true))
            addView(label("Engine setup required", 19, WHITE, true), params(10))
            val jreReady = jreInstaller.isInstalled()
            addView(label(if (jreReady) "Android OpenJDK 21 installed · game renderer still required" else "Android OpenJDK runtime not installed", 13, if (jreReady) GREEN else MUTED), params(6))
            if (!jreReady) addView(action(if (runtimeBusy) "Installing Java 21… $runtimeProgress" else "Install Android Java 21 runtime", false) { installRuntime() }, params(12))
            addView(label("The Android Java runtime is only one part. A compatible LWJGL/graphics/input bridge is still required before Minecraft can run.", 12, MUTED), params(8))
            val play = action("PLAY  ·  ENGINE INCOMPLETE", true) { }
            play.isEnabled = false
            play.alpha = 0.55f
            addView(play, params(14))
            addView(label(if (runtimeBusy) runtimeProgress else "Required next: authenticated game install · Android LWJGL/GL/input bridge", 11, MUTED), params(8))
        }
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            addView(metric("ACTIVE ACCOUNT", activeAccountName() ?: "Not connected"), LinearLayout.LayoutParams(0, -2, 1f))
            addView(metric("JAVA RUNTIME", if (jreInstaller.isInstalled()) "OpenJDK 21 ready" else "Not installed"), LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) })
        }, params(12))
        body.addCard(12) {
            addView(label("QUICK ACCESS", 10, GREEN, true))
            addView(label("Your launcher setup", 18, WHITE, true), params(8))
            addView(action("Account & ownership", false) { page = Page.ACCOUNT; render() }, params(12))
            addView(action("Mods & files", false) { page = Page.LIBRARY; render() }, params(8))
            addView(action("Launcher settings", false) { page = Page.SETTINGS; render() }, params(8))
        }
        body.addView(label("Only official Minecraft metadata is queried. Licensed game files are downloaded only after Microsoft ownership verification; none are included here.", 11, MUTED), params(12))
    }

    private fun versionsPage(body: LinearLayout) {
        body.addView(label("Version library", 26, WHITE, true))
        body.addView(label("Browse Mojang's official Java release catalog.", 13, MUTED), params(5, 14))
        body.addCard {
            addView(label("CATALOG", 10, GREEN, true))
            addView(statusView(label(if (versions.isEmpty()) "Loading version manifest…" else "${versions.size} versions · Mojang manifest", 13, MUTED)), params(8))
            addView(action(if (snapshots) "Snapshots · ON" else "Snapshots · OFF", false) {
                snapshots = !snapshots; render(); loadVersions()
            }, params(10))
            addView(action("Refresh official catalog", false) { loadVersions() }, params(8))
            if (selected != null) {
                val installed = prefs.getStringSet("installed-versions", emptySet())?.contains(selected!!.id) == true
                addView(action(when {
                    gameInstallBusy -> "Installing…"
                    installed -> "Install again · ${selected!!.id}"
                    else -> "Install selected · ${selected!!.id}"
                }, true) { confirmGameInstall() }, params(12))
                if (gameInstallProgress.isNotBlank()) addView(label(gameInstallProgress, 11, MUTED), params(7))
                addView(label("Requires a Microsoft account whose Java Edition entitlement was verified above. Downloads official version files/assets into app-private storage.", 11, MUTED), params(7))
            }
        }
        body.addView(label("RECENT RELEASES", 10, GREEN, true), params(18, 8))
        val list = versions.filter { snapshots || it.type == "release" }.take(80)
        if (list.isEmpty()) {
            body.addCard { addView(label("Waiting for version metadata…", 14, MUTED)) }
        } else list.forEach { version ->
            body.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(15), dp(12), dp(12), dp(12))
                background = round(PANEL, if (version.id == selected?.id) GREEN else PANEL_STROKE, 16)
                val copy = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label(version.id, 16, WHITE, true))
                    addView(label(version.type.uppercase(), 10, MUTED, true), params(3))
                }
                addView(copy, LinearLayout.LayoutParams(0, -2, 1f))
                addView(action(if (version.id == selected?.id) "Selected" else "Select", false) {
                    verifyAndSelect(version)
                }, LinearLayout.LayoutParams(dp(92), dp(42)))
            }, params(0, 8))
        }
    }

    private fun verifyAndSelect(version: MinecraftVersion) {
        toast("Checking official metadata for ${version.id}…")
        worker.execute {
            runCatching { catalog.verifyMetadata(version) }
                .onSuccess {
                    ui.post {
                        selected = version
                        prefs.edit().putString("selected-version", version.id).apply()
                        toast("${version.id} metadata verified")
                        render()
                    }
                }
                .onFailure { e -> ui.post { toast("Verification failed: ${e.message ?: "network error"}") } }
        }
    }

    private fun loadVersions() {
        if (::statusText.isInitialized) statusText.text = "Fetching Mojang metadata…"
        worker.execute {
            runCatching { catalog.list(snapshots) }
                .onSuccess { result ->
                    ui.post {
                        versions = result
                        if (selected == null || selected?.url.isNullOrBlank()) {
                            selected = result.firstOrNull { it.id == prefs.getString("selected-version", null) }
                                ?: result.firstOrNull { it.type == "release" }
                        }
                        selected?.let { prefs.edit().putString("selected-version", it.id).apply() }
                        if (::statusText.isInitialized) statusText.text = "${result.size} versions loaded · Mojang manifest"
                        render()
                    }
                }
                .onFailure { e -> ui.post {
                    if (::statusText.isInitialized) statusText.text = "Catalog unavailable · ${e.message ?: "network error"}"
                    else toast("Mojang catalog unavailable: ${e.message}")
                } }
        }
    }


    private fun confirmGameInstall() {
        if (gameInstallBusy) return
        val version = selected ?: run { toast("Select a Minecraft version first"); return }
        if (tokenStore.accountName() == null) {
            toast("Sign in and verify Java Edition ownership before installing game files")
            page = Page.ACCOUNT; render(); return
        }
        AlertDialog.Builder(this)
            .setTitle("Install ${version.id}?")
            .setMessage("This downloads the official Minecraft client, libraries and asset files to this app. It may use hundreds of megabytes of storage and network data. No game files are bundled with the launcher.")
            .setPositiveButton("Download and verify") { _, _ -> installGameFiles(version) }
            .setNegativeButton("Cancel", null).show()
    }

    private fun installGameFiles(version: MinecraftVersion) {
        gameInstallBusy = true
        gameInstallProgress = "Preparing official downloads…"
        render()
        worker.execute {
            try {
                val installed = MinecraftFilesInstaller().install(
                    version,
                    File(filesDir, "minecraft"),
                    onProgress = { progress ->
                        if (progress.completedFiles == progress.totalFiles || progress.completedFiles % 32 == 0) {
                            ui.post {
                                gameInstallProgress = "${progress.completedFiles}/${progress.totalFiles} files · ${progress.currentFile}"
                                if (page == Page.VERSIONS) render()
                            }
                        }
                    },
                )
                ui.post {
                    gameInstallBusy = false
                    val saved = (prefs.getStringSet("installed-versions", emptySet()) ?: emptySet()).toMutableSet()
                    saved += installed.id
                    prefs.edit().putStringSet("installed-versions", saved).apply()
                    gameInstallProgress = if (installed.hasDesktopNativeLibraries) {
                        "${installed.id} files verified. Android-native LWJGL/graphics libraries are still required to launch."
                    } else "${installed.id} files verified. Android renderer bridge is still required to launch."
                    toast("${installed.id} game files installed and hash-verified")
                    render()
                }
            } catch (error: Exception) {
                ui.post {
                    gameInstallBusy = false
                    gameInstallProgress = "Install failed: ${error.message ?: "download error"}"
                    toast(gameInstallProgress)
                    render()
                }
            }
        }
    }

    private fun libraryPage(body: LinearLayout) {
        body.addView(label("Your library", 26, WHITE, true))
        body.addView(label("Manage files in this app's private Minecraft folders.", 13, MUTED), params(5, 14))
        val kinds = listOf("mods", "resourcepacks", "shaderpacks", "screenshots", "saves")
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            kinds.take(3).forEach { kind -> addView(action(kind, libraryKind == kind) { libraryKind = kind; render() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(5) }) }
        })
        body.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            kinds.drop(3).forEach { kind -> addView(action(kind, libraryKind == kind) { libraryKind = kind; render() }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(5) }) }
        }, params(6, 12))
        val directory = libraryDir(libraryKind)
        val files = directory.listFiles()?.filter { it.isFile }?.sortedBy { it.name }.orEmpty()
        body.addCard {
            addView(label(libraryKind.uppercase(), 10, GREEN, true))
            addView(label("${files.size} file${if (files.size == 1) "" else "s"}", 21, WHITE, true), params(8))
            addView(label(directory.absolutePath, 10, MUTED), params(4))
            addView(action("Import from device", true) { pickFile() }, params(12))
        }
        if (files.isEmpty()) body.addView(label("Nothing here yet. Import a local file to add it to this library.", 13, MUTED), params(14))
        files.forEach { file ->
            body.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(8), dp(10))
                background = round(PANEL, PANEL_STROKE, 14)
                val info = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label(file.name, 13, WHITE, true))
                    addView(label("${file.length() / 1024} KB · ${if (file.name.endsWith(".disabled")) "disabled" else "enabled/local"}", 10, MUTED), params(3))
                }
                addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                addView(action("Remove", false) { file.delete(); render() }, LinearLayout.LayoutParams(dp(82), dp(40)))
            }, params(0, 7))
        }
        body.addView(label("Local files are organized here; mod loading is unavailable until the Android game/graphics engine is complete.", 11, MUTED), params(12))
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/java-archive", "application/zip", "application/x-zip-compressed", "application/octet-stream"))
        }
        startActivityForResult(intent, PICK_FILE)
    }

    @Deprecated("Activity result is kept compatible with the platform-only app")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != PICK_FILE || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        worker.execute {
            runCatching { importLocalFile(uri) }
                .onSuccess { file -> ui.post { toast("Imported ${file.name}"); render() } }
                .onFailure { e -> ui.post { toast("Import failed: ${e.message}") } }
        }
    }

    private fun importLocalFile(uri: Uri): File {
        val name = contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        } ?: "import-${System.currentTimeMillis()}"
        require(name.matches(Regex("[A-Za-z0-9._ ()-]{1,160}"))) { "Unsupported file name" }
        val lower = name.lowercase()
        when (libraryKind) {
            "mods" -> require(lower.endsWith(".jar") || lower.endsWith(".jar.disabled")) { "Mods must be JAR files" }
            "resourcepacks", "shaderpacks" -> require(lower.endsWith(".zip") || lower.endsWith(".zip.disabled")) { "Packs must be ZIP files" }
        }
        val dest = File(libraryDir(libraryKind), name)
        require(!dest.exists()) { "A file with this name is already imported" }
        contentResolver.openInputStream(uri).use { input ->
            requireNotNull(input) { "Selected file could not be opened" }.use { source ->
                dest.outputStream().use { output ->
                    val buffer = ByteArray(32 * 1024)
                    var copied = 0L
                    while (true) {
                        val count = source.read(buffer)
                        if (count < 0) break
                        copied += count
                        require(copied <= MAX_IMPORT_BYTES) { "File is larger than the 256 MB import limit" }
                        output.write(buffer, 0, count)
                    }
                }
            }
        }
        return dest
    }

    private fun settingsPage(body: LinearLayout) {
        body.addView(label("Settings", 26, WHITE, true))
        body.addView(label("Saved launcher preferences and device limits.", 13, MUTED), params(5, 14))
        val memory = getSystemService(ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo().also(memory::getMemoryInfo)
        val maxRamMb = ((info.totalMem / (1024 * 1024) * 0.60).toInt()).coerceAtMost(6144).coerceAtLeast(768)
        val selectedRam = prefs.getInt("ram-mb", 2048).coerceAtMost(maxRamMb).coerceAtLeast(512)
        body.addCard {
            addView(label("PERFORMANCE PROFILE", 10, GREEN, true))
            addView(label(prefs.getString("profile", "BALANCED") ?: "BALANCED", 20, WHITE, true), params(8))
            listOf("LOW", "BALANCED", "HIGH").forEach { preset ->
                addView(action(preset, prefs.getString("profile", "BALANCED") == preset) {
                    prefs.edit().putString("profile", preset).apply()
                    when (preset) {
                        "LOW" -> { prefs.edit().putInt("chunks", 4).putInt("ram-mb", minOf(2048, maxRamMb)).apply() }
                        "BALANCED" -> { prefs.edit().putInt("chunks", 6).putInt("ram-mb", minOf(2560, maxRamMb)).apply() }
                        else -> Unit
                    }
                    render()
                }, params(8))
            }
            addView(label("LOW: 4 chunks · up to 2 GB. BALANCED: 6 chunks · memory capped by this device. HIGH: manual allocation.", 11, MUTED), params(8))
        }
        body.addCard(12) {
            addView(label("MEMORY ALLOCATION", 10, GREEN, true))
            val ramLabel = label("${selectedRam} MB · device cap ${maxRamMb} MB", 15, WHITE, true)
            addView(ramLabel, params(8))
            val seek = SeekBar(this@MainActivity).apply {
                max = ((maxRamMb - 512) / 256).coerceAtLeast(1)
                progress = ((selectedRam - 512) / 256).coerceIn(0, max)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, progress: Int, fromUser: Boolean) {
                        val mb = 512 + progress * 256
                        ramLabel.text = "$mb MB · device cap ${maxRamMb} MB"
                        if (fromUser) prefs.edit().putInt("ram-mb", mb).putString("profile", "HIGH").apply()
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) = Unit
                    override fun onStopTrackingTouch(bar: SeekBar?) = Unit
                })
                progressTintList = android.content.res.ColorStateList.valueOf(GREEN)
                thumbTintList = android.content.res.ColorStateList.valueOf(GREEN)
            }
            addView(seek, params(6))
            addView(label("This is a saved launch preference; no game JVM is installed yet.", 11, MUTED))
        }
        body.addCard(12) {
            addView(label("DISPLAY & CONTROLS", 10, GREEN, true))
            addView(label("Resolution scale", 14, WHITE, true), params(10))
            val scales = listOf("50%", "75%", "100%")
            addView(LinearLayout(this@MainActivity).apply {
                scales.forEach { scale -> addView(action(scale, prefs.getString("resolution", "75%") == scale) {
                    prefs.edit().putString("resolution", scale).apply(); render()
                }, LinearLayout.LayoutParams(0, dp(44), 1f).apply { rightMargin = dp(5) }) }
            }, params(6))
            addView(action("Touch controls: ${if (prefs.getBoolean("touch-controls", true)) "ON" else "OFF"}", false) {
                prefs.edit().putBoolean("touch-controls", !prefs.getBoolean("touch-controls", true)).apply(); render()
            }, params(10))
            addView(label("Display and touch settings are stored, ready for a future game surface.", 11, MUTED), params(8))
        }
        body.addCard(12) {
            addView(label("GRAPHICS ENGINE", 10, GREEN, true))
            addView(label("Android GPU surface check", 16, WHITE, true), params(8))
            addView(label("Creates a real EGL / OpenGL ES context and reports GPU capabilities. This is a device test, not Minecraft gameplay.", 12, MUTED), params(5))
            addView(action("Run GPU / EGL check", false) {
                startActivity(Intent(this@MainActivity, GraphicsProbeActivity::class.java))
            }, params(12))
            addView(label("Minecraft rendering remains blocked until the game-side LWJGL / GLFW Android bridge is connected.", 11, MUTED), params(7))
        }
    }


    private fun installRuntime() {
        if (runtimeBusy) return
        if (Build.VERSION.SDK_INT < AndroidJreInstaller.MIN_ANDROID_API) {
            toast("OpenJDK 21 Android runtime needs Android 10 or newer")
            return
        }
        runtimeBusy = true
        runtimeProgress = "Preparing verified Java runtime…"
        render()
        worker.execute {
            try {
                jreInstaller.install(onProgress = { progress ->
                    val percent = if (progress.totalBytes > 0) progress.receivedBytes * 100 / progress.totalBytes else 0
                    ui.post {
                        runtimeProgress = if (progress.totalBytes > 0) "Downloading OpenJDK… $percent%" else "Downloading OpenJDK… ${progress.receivedBytes / 1024} KB"
                        if (page == Page.HOME) render()
                    }
                })
                ui.post {
                    runtimeBusy = false
                    runtimeProgress = "OpenJDK 21 installed and validated. Graphics bridge still required."
                    toast("Android OpenJDK 21 installed")
                    render()
                }
            } catch (error: Exception) {
                ui.post {
                    runtimeBusy = false
                    runtimeProgress = "Runtime install failed: ${error.message ?: "download/extraction error"}"
                    toast(runtimeProgress)
                    render()
                }
            }
        }
    }

    private fun accountPage(body: LinearLayout) {
        body.addView(label("Accounts", 26, WHITE, true))
        body.addView(label("Create local offline profiles, or sign in with Microsoft for ownership-verified access.", 13, MUTED), params(5, 14))

        val selectedLocal = localAccounts.selected()
        body.addCard {
            addView(label("LOCAL / OFFLINE PROFILES", 10, GREEN, true))
            addView(label(selectedLocal?.username ?: "No local profile selected", 20, WHITE, true), params(9))
            addView(label(selectedLocal?.let { "Offline UUID · ${it.uuid}" } ?: "Create a username profile. No password or network account is needed.", 11, MUTED), params(5))
            addView(label("Offline profiles provide a local player identity once game launching is available. They do not authenticate ownership or grant access to online-mode servers.", 12, MUTED), params(8))
            if (selectedLocal != null) addView(action(if (prefs.getString("account-mode", "auto") == "local") "Using local profile" else "Use local profile", true) {
                prefs.edit().putString("account-mode", "local").apply(); render()
            }, params(12))
            addView(action("＋  Create local profile", false) { showCreateLocalProfile() }, params(8))
        }
        localAccounts.profiles().forEach { profile ->
            body.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(12), dp(10), dp(8), dp(10))
                background = round(PANEL, PANEL_STROKE, 14)
                val info = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(label(profile.username, 14, WHITE, true))
                    addView(label("Offline UUID · ${profile.uuid.take(8)}…", 10, MUTED), params(3))
                }
                addView(info, LinearLayout.LayoutParams(0, -2, 1f))
                addView(action("Select", false) { localAccounts.select(profile); prefs.edit().putString("account-mode", "local").apply(); render() }, LinearLayout.LayoutParams(dp(82), dp(40)))
                addView(action("Delete", false) {
                    AlertDialog.Builder(this@MainActivity).setTitle("Delete ${profile.username}?")
                        .setMessage("This removes the local profile entry. It does not delete worlds or saves.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Delete") { _, _ -> localAccounts.delete(profile); render() }.show()
                }, LinearLayout.LayoutParams(dp(76), dp(40)).apply { leftMargin = dp(5) })
            }, params(8))
        }

        body.addCard(14) {
            val microsoftName = tokenStore.accountName()
            addView(label("MICROSOFT ACCOUNT", 10, GREEN, true))
            addView(label(microsoftName ?: "Not connected", 18, WHITE, true), params(9))
            addView(label("Microsoft device authorization opens Microsoft's own page. Passwords are never entered in the launcher.", 12, MUTED), params(6))
            if (microsoftName != null) {
                addView(label("Java Edition ownership was checked at sign-in.", 11, GREEN), params(6))
                addView(action(if (prefs.getString("account-mode", "auto") == "microsoft") "Using Microsoft account" else "Use Microsoft account", true) {
                    prefs.edit().putString("account-mode", "microsoft").apply(); render()
                }, params(12))
                addView(action("Sign out of Microsoft", false) {
                    tokenStore.clear()
                    if (prefs.getString("account-mode", "auto") == "microsoft") {
                        prefs.edit().putString("account-mode", if (localAccounts.selected() != null) "local" else "auto").apply()
                    }
                    render()
                }, params(8))
            } else {
                addView(action("Sign in with Microsoft", true) { beginSignIn() }, params(12))
            }
        }
        body.addView(label("Microsoft ownership is required to install licensed game assets. Local profiles are not a substitute for a purchased account.", 11, MUTED), params(12))
    }

    private fun showCreateLocalProfile() {
        val nameInput = EditText(this).apply {
            hint = "Player name (3–16 characters)"
            inputType = InputType.TYPE_CLASS_TEXT
            isSingleLine = true
            setTextColor(WHITE)
            setHintTextColor(MUTED)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Create local profile")
            .setMessage("Choose an offline player name. This profile does not sign in to Microsoft.")
            .setView(nameInput)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Create", null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                runCatching { localAccounts.create(nameInput.text.toString()) }
                    .onSuccess {
                        prefs.edit().putString("account-mode", "local").apply()
                        dialog.dismiss()
                        toast("Local profile ${it.username} created")
                        render()
                    }
                    .onFailure { nameInput.error = it.message ?: "Could not create profile" }
            }
        }
        dialog.show()
    }

    private fun activeAccountName(): String? = when (prefs.getString("account-mode", "auto")) {
        "local" -> localAccounts.selected()?.username
        "microsoft" -> tokenStore.accountName()
        else -> localAccounts.selected()?.username ?: tokenStore.accountName()
    }

    private fun activeAccountKind(): String? = when (prefs.getString("account-mode", "auto")) {
        "local" -> if (localAccounts.selected() != null) "local" else null
        "microsoft" -> if (tokenStore.accountName() != null) "microsoft" else null
        else -> if (localAccounts.selected() != null) "local" else if (tokenStore.accountName() != null) "microsoft" else null
    }

    private fun beginSignIn() {
        val clientId = BuildConfig.MICROSOFT_CLIENT_ID.trim()
        if (clientId.isEmpty()) {
            AlertDialog.Builder(this).setTitle("Microsoft registration required")
                .setMessage("Configure your public-client device-code app registration, then set MICROSOFT_CLIENT_ID in local.properties.")
                .setPositiveButton("OK", null).show()
            return
        }
        toast("Requesting a Microsoft sign-in code…")
        worker.execute {
            try {
                val flow = MicrosoftDeviceFlow(clientId)
                val device = flow.requestCode()
                ui.post {
                    AlertDialog.Builder(this).setTitle("Sign in with Microsoft")
                        .setMessage("On Microsoft's sign-in page, enter:\n\n${device.userCode}\n\nExpires in about ${device.expiresIn / 60} minutes.")
                        .setPositiveButton("Open sign-in") { _, _ -> startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(device.verificationUri))) }
                        .setNegativeButton("Already opened", null).show()
                }
                val tokens = flow.poll(device)
                val account = MinecraftServicesAuth().signIn(tokens.accessToken)
                tokenStore.save(tokens, account)
                prefs.edit().putString("account-mode", "microsoft").apply()
                ui.post { toast("Signed in · ${account.username}"); render() }
            } catch (e: Exception) {
                ui.post { toast(e.message ?: "Sign-in failed") }
            }
        }
    }

    private fun libraryDir(kind: String): File = File(filesDir, "minecraft/$kind").apply { mkdirs() }
    private fun metric(title: String, value: String) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(13), dp(14), dp(13), dp(14))
        background = round(PANEL, PANEL_STROKE, 16)
        addView(label(title, 9, GREEN, true)); addView(label(value, 12, WHITE, true), params(6))
    }
    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; setPadding(dp(17), dp(17), dp(17), dp(17))
        background = round(PANEL, PANEL_STROKE, 20)
    }
    private fun LinearLayout.addCard(top: Int = 0, content: LinearLayout.() -> Unit) {
        val panel = card().apply(content)
        addView(panel, params(top, 0))
    }
    private fun statusView(view: TextView): TextView { statusText = view; return view }
    private fun action(title: String, primary: Boolean, click: () -> Unit) = Button(this).apply {
        text = title; isAllCaps = false; textSize = 13f; minHeight = dp(42); minimumHeight = dp(42)
        setTextColor(if (primary) BG else WHITE)
        background = round(if (primary) GREEN else PANEL_ALT, if (primary) GREEN else PANEL_STROKE, 13)
        setPadding(dp(10), 0, dp(10), 0); setOnClickListener { click() }
    }
    private fun label(value: String, size: Int, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size.toFloat(); setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        setLineSpacing(dp(2).toFloat(), 1f)
    }
    private fun round(fill: Int, stroke: Int, radius: Int) = GradientDrawable().apply {
        setColor(fill); setCornerRadius(dp(radius).toFloat()); setStroke(dp(1), stroke)
    }
    private fun params(top: Int = 0, bottom: Int = 0) = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
        topMargin = dp(top); bottomMargin = dp(bottom)
    }
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun toast(value: String) = Toast.makeText(this, value, Toast.LENGTH_LONG).show()
    override fun onDestroy() { worker.shutdownNow(); super.onDestroy() }

    companion object {
        private const val PICK_FILE = 41
        private const val MAX_IMPORT_BYTES = 256L * 1024 * 1024
        private val BG = Color.rgb(8, 14, 10)
        private val PANEL = Color.rgb(17, 27, 20)
        private val PANEL_ALT = Color.rgb(25, 40, 30)
        private val PANEL_STROKE = Color.rgb(43, 61, 47)
        private val GREEN = Color.rgb(112, 224, 139)
        private val WHITE = Color.rgb(239, 246, 240)
        private val MUTED = Color.rgb(157, 177, 162)
    }
}
