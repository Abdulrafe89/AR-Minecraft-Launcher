package com.abdulrafe89.launcher.downloads

import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** Downloads to a temporary file, verifies its digest, then atomically replaces the destination. */
class VerifiedDownloader {
    fun download(
        url: String,
        expectedSha1: String,
        destination: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) = downloadVerified(url, expectedSha1, "SHA-1", Regex("[0-9a-fA-F]{40}"), destination, onProgress, isCancelled)

    fun downloadSha256(
        url: String,
        expectedSha256: String,
        destination: File,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        isCancelled: () -> Boolean = { false },
    ) = downloadVerified(url, expectedSha256, "SHA-256", Regex("[0-9a-fA-F]{64}"), destination, onProgress, isCancelled)

    private fun downloadVerified(
        url: String,
        expectedDigest: String,
        algorithm: String,
        format: Regex,
        destination: File,
        onProgress: (Long, Long) -> Unit,
        isCancelled: () -> Boolean,
    ) {
        require(format.matches(expectedDigest)) { "Expected $algorithm digest is invalid" }
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, destination.name + ".part")
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
        }
        try {
            connection.connect()
            check(connection.responseCode in 200..299) { "Download failed with HTTP ${connection.responseCode}" }
            val total = connection.contentLengthLong
            val digest = MessageDigest.getInstance(algorithm)
            var received = 0L
            connection.inputStream.use { input ->
                FileOutputStream(temporary).use { output ->
                    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                    while (true) {
                        check(!isCancelled()) { "Download cancelled" }
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        digest.update(buffer, 0, count)
                        received += count
                        onProgress(received, total)
                    }
                    output.fd.sync()
                }
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            check(actual.equals(expectedDigest, ignoreCase = true)) { "$algorithm mismatch for downloaded file" }
            check(temporary.renameTo(destination)) { "Could not move verified download into place" }
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        } finally {
            connection.disconnect()
        }
    }
}
