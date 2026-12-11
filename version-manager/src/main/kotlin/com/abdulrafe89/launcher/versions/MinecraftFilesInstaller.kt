package com.abdulrafe89.launcher.versions

import com.abdulrafe89.launcher.downloads.VerifiedDownloader
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.CompletionService
import java.util.concurrent.ExecutorCompletionService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Installs Mojang's official version JSON, client jar, Maven artifacts and asset objects. */
class MinecraftFilesInstaller(
    private val catalog: MinecraftVersionCatalog = MinecraftVersionCatalog(),
    private val downloader: VerifiedDownloader = VerifiedDownloader(),
) {
    data class Progress(val completedFiles: Int, val totalFiles: Int, val currentFile: String)
    data class InstalledVersion(
        val id: String,
        val directory: File,
        val clientJar: File,
        val libraries: List<File>,
        val assetIndexId: String,
        val mainClass: String,
        val hasDesktopNativeLibraries: Boolean,
    )
    private data class Job(val url: String, val sha1: String, val destination: File)

    fun install(
        version: MinecraftVersion,
        minecraftDirectory: File,
        onProgress: (Progress) -> Unit = {},
        cancelled: () -> Boolean = { false },
    ): InstalledVersion {
        require(version.id.matches(Regex("[A-Za-z0-9._-]{1,80}"))) { "Invalid Minecraft version id" }
        val root = minecraftDirectory.canonicalFile
        val metadata = catalog.verifyMetadata(version)
        val versionDirectory = safeChild(root, "versions/${version.id}")
        check(versionDirectory.mkdirs() || versionDirectory.isDirectory) { "Cannot create version folder" }
        val versionJson = safeChild(root, "versions/${version.id}/${version.id}.json")
        versionJson.writeText(metadata.toString())

        val client = metadata.getJSONObject("downloads").getJSONObject("client")
        val clientJar = safeChild(root, "versions/${version.id}/${version.id}.jar")
        val jobs = linkedMapOf<String, Job>()
        jobs[clientJar.absolutePath] = job(client.getString("url"), client.getString("sha1"), clientJar)

        val libraryFiles = mutableListOf<File>()
        var hasDesktopNatives = false
        val libraryArray = metadata.optJSONArray("libraries")
        if (libraryArray != null) {
            for (index in 0 until libraryArray.length()) {
                val library = libraryArray.getJSONObject(index)
                if (!rulesAllow(library)) continue
                val downloads = library.optJSONObject("downloads") ?: continue
                val artifact = downloads.optJSONObject("artifact")
                if (artifact != null) {
                    val relativePath = artifact.optString("path")
                    if (relativePath.isNotBlank()) {
                        val target = safeChild(root, "libraries/$relativePath")
                        jobs[target.absolutePath] = job(artifact.getString("url"), artifact.getString("sha1"), target)
                        libraryFiles += target
                    }
                }
                val classifiers = downloads.optJSONObject("classifiers")
                if (classifiers != null) {
                    val keys = classifiers.keys()
                    while (keys.hasNext()) if (keys.next().startsWith("natives-")) hasDesktopNatives = true
                }
            }
        }

        val assetIndex = metadata.getJSONObject("assetIndex")
        val assetId = assetIndex.getString("id")
        val indexFile = safeChild(root, "assets/indexes/$assetId.json")
        jobs[indexFile.absolutePath] = job(assetIndex.getString("url"), assetIndex.getString("sha1"), indexFile)
        addLoggingConfigJob(metadata, root, jobs)

        val cancelledFlag = AtomicBoolean(false)
        try {
            runJobs(jobs.values.toList(), cancelledFlag, cancelled, onProgress)
            check(sha1(indexFile) == assetIndex.getString("sha1")) { "Downloaded asset index failed SHA-1 verification" }
            val indexJson = JSONObject(indexFile.readText())
            val objects = indexJson.getJSONObject("objects")
            val assetJobs = ArrayList<Job>(objects.length())
            val keys = objects.keys()
            while (keys.hasNext()) {
                val asset = objects.getJSONObject(keys.next())
                val hash = asset.getString("hash").lowercase()
                require(hash.matches(Regex("[0-9a-f]{40}"))) { "Invalid asset hash in index" }
                val target = safeChild(root, "assets/objects/${hash.substring(0, 2)}/$hash")
                assetJobs += job("https://resources.download.minecraft.net/${hash.substring(0, 2)}/$hash", hash, target)
            }
            runJobs(assetJobs.distinctBy { it.destination.absolutePath }, cancelledFlag, cancelled) { progress ->
                onProgress(progress.copy(
                    completedFiles = jobs.size + progress.completedFiles,
                    totalFiles = jobs.size + progress.totalFiles,
                ))
            }
        } catch (error: Throwable) {
            cancelledFlag.set(true)
            throw error
        }

        val mainClass = metadata.optString("mainClass")
        check(mainClass.isNotBlank()) { "Minecraft metadata has no mainClass" }
        return InstalledVersion(version.id, versionDirectory, clientJar, libraryFiles.distinct(), assetId, mainClass, hasDesktopNatives)
    }

    private fun addLoggingConfigJob(metadata: JSONObject, root: File, jobs: MutableMap<String, Job>) {
        val file = metadata.optJSONObject("logging")?.optJSONObject("client")?.optJSONObject("file") ?: return
        val id = file.optString("id")
        if (id.isBlank()) return
        val target = safeChild(root, "assets/log_configs/$id")
        jobs[target.absolutePath] = job(file.getString("url"), file.getString("sha1"), target)
    }

    private fun runJobs(
        jobs: List<Job>,
        stopped: AtomicBoolean,
        externallyCancelled: () -> Boolean,
        onProgress: (Progress) -> Unit,
    ) {
        val workerPool = Executors.newFixedThreadPool(PARALLEL_DOWNLOADS)
        val pending: CompletionService<String> = ExecutorCompletionService(workerPool)
        val futures = jobs.map { job ->
            pending.submit<String> {
                check(!stopped.get() && !externallyCancelled()) { "Installation cancelled" }
                if (!isVerified(job.destination, job.sha1)) {
                    downloader.download(job.url, job.sha1, job.destination, isCancelled = { stopped.get() || externallyCancelled() })
                }
                job.destination.name
            }
        }
        try {
            var completed = 0
            while (completed < futures.size) {
                check(!externallyCancelled()) { "Installation cancelled" }
                val name = pending.take().get()
                completed++
                onProgress(Progress(completed, futures.size, name))
            }
        } catch (error: Throwable) {
            stopped.set(true)
            futures.forEach { it.cancel(true) }
            throw error.cause ?: error
        } finally {
            workerPool.shutdownNow()
        }
    }

    private fun rulesAllow(library: JSONObject): Boolean {
        val rules = library.optJSONArray("rules") ?: return true
        if (rules.length() == 0) return true
        var allowed = false
        for (i in 0 until rules.length()) {
            val rule = rules.getJSONObject(i)
            val os = rule.optJSONObject("os")
            val osName = os?.optString("name")
            val matches = osName == null || osName == "linux"
            if (matches) allowed = rule.optString("action") == "allow"
        }
        return allowed
    }

    private fun job(url: String, sha1: String, target: File): Job {
        require(URL(url).protocol == "https") { "Minecraft artifact URL must use HTTPS" }
        require(sha1.matches(Regex("[0-9a-fA-F]{40}"))) { "Minecraft metadata contains an invalid SHA-1" }
        return Job(url, sha1, target)
    }

    private fun safeChild(root: File, relative: String): File {
        val target = File(root, relative).canonicalFile
        require(target.toPath().startsWith(root.toPath())) { "Minecraft metadata path escapes the game folder" }
        return target
    }

    private fun isVerified(file: File, expected: String): Boolean = file.isFile && sha1(file).equals(expected, true)

    private fun sha1(file: File): String {
        val digest = MessageDigest.getInstance("SHA-1")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object { private const val PARALLEL_DOWNLOADS = 4 }
}
