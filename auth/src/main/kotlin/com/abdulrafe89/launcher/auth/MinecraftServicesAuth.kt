package com.abdulrafe89.launcher.auth

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Xbox Live -> XSTS -> Minecraft Services ownership/profile exchange. */
class MinecraftServicesAuth {
    fun signIn(microsoftAccessToken: String): MinecraftAccount {
        val xbox = postJson("https://user.auth.xboxlive.com/user/authenticate", JSONObject()
            .put("Properties", JSONObject()
                .put("AuthMethod", "RPS")
                .put("SiteName", "user.auth.xboxlive.com")
                .put("RpsTicket", "d=$microsoftAccessToken"))
            .put("RelyingParty", "http://auth.xboxlive.com")
            .put("TokenType", "JWT"))
        val xboxToken = xbox.getString("Token")
        val xui = xbox.getJSONObject("DisplayClaims").getJSONArray("xui").getJSONObject(0)
        val userHash = xui.getString("uhs")
        val xsts = postJson("https://xsts.auth.xboxlive.com/xsts/authorize", JSONObject()
            .put("Properties", JSONObject().put("SandboxId", "RETAIL").put("UserTokens", JSONArray().put(xboxToken)))
            .put("RelyingParty", "rp://api.minecraftservices.com/")
            .put("TokenType", "JWT"))
        val xstsToken = xsts.getString("Token")
        val identity = "XBL3.0 x=$userHash;$xstsToken"
        val minecraft = postJson("https://api.minecraftservices.com/authentication/login_with_xbox", JSONObject()
            .put("identityToken", identity))
        val minecraftToken = minecraft.getString("access_token")
        val entitlements = getJson("https://api.minecraftservices.com/entitlements/mcstore", minecraftToken)
        if (entitlements.optJSONArray("items")?.length().let { (it ?: 0) == 0 }) {
            throw MinecraftOwnershipRequired()
        }
        val profile = getJson("https://api.minecraftservices.com/minecraft/profile", minecraftToken)
        return MinecraftAccount(
            username = profile.getString("name"),
            uuid = profile.getString("id"),
            accessToken = minecraftToken,
            expiresAtEpochSeconds = minecraft.optLong("expires_in", 0) + System.currentTimeMillis() / 1000L,
        )
    }

    private fun postJson(address: String, body: JSONObject): JSONObject = request(address, body.toString(), null)
    private fun getJson(address: String, bearer: String): JSONObject = request(address, null, bearer)

    private fun request(address: String, body: String?, bearer: String?): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = if (body == null) "GET" else "POST"
            connectTimeout = 15_000
            readTimeout = 20_000
            setRequestProperty("Accept", "application/json")
            if (bearer != null) setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
        }
        try {
            if (body != null) connection.outputStream.bufferedWriter(Charsets.UTF_8).use { it.write(body) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (code !in 200..299) throw IOException("Account service rejected the request (HTTP $code)")
            return JSONObject(text)
        } finally {
            connection.disconnect()
        }
    }
}

data class MinecraftAccount(
    val username: String,
    val uuid: String,
    val accessToken: String,
    val expiresAtEpochSeconds: Long,
)

class MinecraftOwnershipRequired : IOException("This Microsoft account does not own Minecraft: Java Edition")
