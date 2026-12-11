package com.abdulrafe89.launcher.runtime

import com.abdulrafe89.launcher.downloads.VerifiedDownloader
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import java.io.File
import java.io.FileInputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.Locale

/**
 * Installs a pinned, ARM64 Android OpenJDK 21 image. The JRE is fetched after the user asks for it;
 * no runtime binaries are embedded in the launcher APK.
 */
class AndroidJreInstaller(
    private val runtimesDirectory: File,
    private val sdkInt: Int,
    private val supportedAbis: List<String>,
    private val downloader: VerifiedDownloader = VerifiedDownloader(),
) {
    data class Progress(val receivedBytes: Long, val totalBytes: Long)

    val javaHome: File get() = File(runtimesDirectory, "jre-21")

    fun isInstalled(): Boolean = RuntimeReadiness.inspect(javaHome) == RuntimeReadiness.Status.READY

    fun install(onProgress: (Progress) -> Unit = {}, cancelled: () -> Boolean = { false }): File {
        require(sdkInt >= MIN_ANDROID_API) { "This Android 21 runtime requires Android 10 (API 29) or newer" }
        require(supportedAbis.any { it == "arm64-v8a" }) { "This Java runtime is built for ARM64 devices" }
        val archive = File(runtimesDirectory, "jre21-android-arm64.tar.xz")
        val runtimeChecksum = sha256(archive)
        if (runtimeChecksum != ARCHIVE_SHA256) {
            archive.delete()
            downloader.downloadSha256(ARCHIVE_URL, ARCHIVE_SHA256, archive,
                onProgress = { received, total -> onProgress(Progress(received, total)) },
                isCancelled = cancelled)
        }
        check(sha256(archive) == ARCHIVE_SHA256) { "Downloaded Java runtime failed SHA-256 verification" }
        extractTransactionally(archive, cancelled)
        check(isInstalled()) { "Runtime files were extracted but validation failed" }
        archive.delete()
        return javaHome
    }

    private fun extractTransactionally(archive: File, cancelled: () -> Boolean) {
        runtimesDirectory.mkdirs()
        val stage = File(runtimesDirectory, ".jre-21-stage")
        stage.deleteRecursively()
        check(stage.mkdirs()) { "Cannot create runtime staging folder" }
        val stageRoot = stage.toPath().toRealPath()
        var expandedBytes = 0L
        try {
            FileInputStream(archive).use { file ->
                XZCompressorInputStream(file).use { xz ->
                    TarArchiveInputStream(xz).use { tar ->
                        while (true) {
                            check(!cancelled()) { "Runtime installation cancelled" }
                            val entry = tar.nextEntry ?: break
                            val output = safeResolve(stageRoot, entry.name)
                            require(output != stageRoot) { "Unexpected runtime archive root entry" }
                            if (entry.isDirectory) {
                                Files.createDirectories(output)
                                continue
                            }
                            Files.createDirectories(output.parent)
                            require(output.parent.toRealPath().startsWith(stageRoot)) { "Archive parent escapes runtime directory" }
                            when {
                                entry.isSymbolicLink -> {
                                    val linkText = Path.of(entry.linkName)
                                    require(!linkText.isAbsolute) { "Absolute symlinks are not allowed in the runtime archive" }
                                    val target = output.parent.resolve(linkText).normalize()
                                    require(target.startsWith(stageRoot)) { "Runtime symlink escapes runtime directory" }
                                    Files.createSymbolicLink(output, linkText)
                                }
                                entry.isLink -> {
                                    val link = safeResolve(stageRoot, entry.linkName)
                                    require(Files.exists(link)) { "Runtime hard link target is missing" }
                                    Files.createLink(output, link)
                                }
                                entry.isFile -> {
                                    require(entry.size >= 0 && entry.size <= MAX_FILE_BYTES) { "Runtime archive entry is too large" }
                                    expandedBytes += entry.size
                                    require(expandedBytes <= MAX_EXPANDED_BYTES) { "Runtime archive expanded beyond its safety limit" }
                                    Files.newOutputStream(output).use { sink -> tar.copyTo(sink) }
                                    check(output.toFile().length() == entry.size) { "Truncated runtime file: ${entry.name}" }
                                }
                                else -> throw IllegalArgumentException("Unsupported runtime archive entry: ${entry.name}")
                            }
                        }
                    }
                }
            }
            val extractedHome = File(stage, "jre-21")
            check(RuntimeReadiness.inspect(extractedHome) == RuntimeReadiness.Status.READY) { "Runtime archive has an invalid JRE layout" }
            val backup = File(runtimesDirectory, ".jre-21-old")
            backup.deleteRecursively()
            if (javaHome.exists()) check(javaHome.renameTo(backup)) { "Could not stage the previous runtime" }
            if (!extractedHome.renameTo(javaHome)) {
                if (backup.exists()) backup.renameTo(javaHome)
                error("Could not activate the new runtime")
            }
            backup.deleteRecursively()
        } catch (error: Throwable) {
            stage.deleteRecursively()
            throw error
        }
        stage.deleteRecursively()
    }

    private fun safeResolve(root: Path, entry: String): Path {
        val relative = Path.of(entry)
        require(!relative.isAbsolute) { "Absolute paths are not allowed in the runtime archive" }
        val resolved = root.resolve(relative).normalize()
        require(resolved.startsWith(root)) { "Runtime archive path escapes destination" }
        return resolved
    }

    private fun sha256(file: File): String {
        if (!file.isFile) return ""
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    companion object {
        const val MIN_ANDROID_API = 29
        const val RUNTIME_VERSION = "OpenJDK 21.0.12+8 Android ARM64"
        const val ARCHIVE_URL = "https://github.com/Unxkki/nlauncher-jre-android/releases/download/jre21-21.0.12.8-nl1/jre21-android-arm64.tar.xz"
        const val ARCHIVE_SHA256 = "60f96068aa26f8d36241de8ff82b13484ee3a4c2033bda6aa1a0008fef7ff869"
        private const val MAX_FILE_BYTES = 256L * 1024 * 1024
        private const val MAX_EXPANDED_BYTES = 1024L * 1024 * 1024
    }
}
