package com.abdulrafe89.launcher.versions

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class MinecraftVersion(val id: String, val type: String, val url: String, val sha1: String)

class MinecraftVersionCatalog {
    fun list(includeSnapshots: Boolean): List<MinecraftVersion> {
        val json = JSONObject(getText(MANIFEST))
        val entries = json.getJSONArray("versions")
        return buildList {
            for (i in 0 until entries.length()) {
                val entry = entries.getJSONObject(i)
                val type = entry.getString("type")
                if (type == "release" || includeSnapshots && type == "snapshot") {
                    add(MinecraftVersion(entry.getString("id"), type, entry.getString("url"), entry.getString("sha1")))
                }
            }
        }
    }

    fun verifyMetadata(version: MinecraftVersion): JSONObject {
        val text = getText(version.url)
        val actual = MessageDigest.getInstance("SHA-1").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        if (!actual.equals(version.sha1, true)) throw IOException("Metadata SHA-1 verification failed")
        return JSONObject(text)
    }

    private fun getText(address: String): String {
        val conn = (URL(address).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15000; readTimeout = 20000; requestMethod = "GET"
        }
        try {
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally { conn.disconnect() }
    }

    companion object { const val MANIFEST = "https://piston-meta.mojang.com/mc/game/version_manifest_v2.json" }
}
