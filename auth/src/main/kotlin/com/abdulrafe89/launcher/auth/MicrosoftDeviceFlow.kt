package com.abdulrafe89.launcher.auth

import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class MicrosoftDeviceFlow(private val clientId: String) {
    init { require(clientId.isNotBlank()) { "Microsoft client ID is not configured" } }

    fun requestCode(): DeviceCode {
        val json = post(DEVICE_URL, mapOf("client_id" to clientId, "scope" to "XboxLive.signin offline_access"))
        return DeviceCode(json.getString("device_code"), json.getString("user_code"),
            json.optString("verification_uri", "https://microsoft.com/devicelogin"),
            json.getInt("expires_in"), json.optInt("interval", 5))
    }

    fun poll(code: DeviceCode): MicrosoftTokens {
        val expiry = System.currentTimeMillis() + code.expiresIn * 1000L
        var interval = code.interval.coerceAtLeast(1)
        while (System.currentTimeMillis() < expiry) {
            Thread.sleep(interval * 1000L)
            val result = postAllowError(TOKEN_URL, mapOf(
                "grant_type" to "urn:ietf:params:oauth:grant-type:device_code",
                "client_id" to clientId,
                "device_code" to code.deviceCode,
            ))
            when (result.optString("error")) {
                "" -> return MicrosoftTokens(result.getString("access_token"), result.optString("refresh_token"))
                "authorization_pending" -> Unit
                "slow_down" -> interval += 5
                "authorization_declined", "expired_token" -> throw IOException("Microsoft sign-in cancelled or expired")
                else -> if (result.has("error")) throw IOException("Microsoft OAuth request failed")
            }
        }
        throw IOException("Microsoft sign-in code expired")
    }

    private fun post(url: String, values: Map<String, String>): JSONObject = postAllowError(url, values).also {
        if (it.has("error")) throw IOException("Microsoft OAuth request failed")
    }

    private fun postAllowError(url: String, values: Map<String, String>): JSONObject {
        val body = values.entries.joinToString("&") { (k, v) -> "${enc(k)}=${enc(v)}" }
        val c = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 15000; readTimeout = 20000
            doOutput = true; setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
        }
        try {
            c.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            val stream = if (c.responseCode in 200..299) c.inputStream else c.errorStream
            return JSONObject(stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty())
        } finally { c.disconnect() }
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    companion object {
        private const val DEVICE_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"
        private const val TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token"
    }
}

data class DeviceCode(val deviceCode: String, val userCode: String, val verificationUri: String, val expiresIn: Int, val interval: Int)
data class MicrosoftTokens(val accessToken: String, val refreshToken: String)
