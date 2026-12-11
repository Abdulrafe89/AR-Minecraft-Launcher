package com.abdulrafe89.arminecraftlauncher

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.UUID

/** Stores local/offline player profiles separately from verified Microsoft credentials. */
class LocalAccountStore(context: Context) {
    private val preferences = context.getSharedPreferences("local-player-profiles", Context.MODE_PRIVATE)

    data class Profile(val username: String, val uuid: String)

    fun profiles(): List<Profile> = runCatching {
        val array = JSONArray(preferences.getString(KEY_PROFILES, "[]"))
        buildList {
            for (i in 0 until array.length()) {
                val item = array.getJSONObject(i)
                add(Profile(item.getString("username"), item.getString("uuid")))
            }
        }
    }.getOrDefault(emptyList())

    fun selected(): Profile? {
        val id = preferences.getString(KEY_SELECTED, null) ?: return null
        return profiles().firstOrNull { it.uuid == id }
    }

    fun create(usernameInput: String): Profile {
        val username = usernameInput.trim()
        require(username.matches(USERNAME)) { "Use a 3–16 character Minecraft name: letters, numbers or underscore." }
        require(profiles().none { it.username.equals(username, ignoreCase = true) }) { "That local profile already exists." }
        val offlineUuid = UUID.nameUUIDFromBytes("OfflinePlayer:$username".toByteArray(StandardCharsets.UTF_8)).toString().replace("-", "")
        val profile = Profile(username, offlineUuid)
        save(profiles() + profile)
        preferences.edit().putString(KEY_SELECTED, profile.uuid).apply()
        return profile
    }

    fun select(profile: Profile) {
        require(profiles().any { it.uuid == profile.uuid }) { "Local profile no longer exists" }
        preferences.edit().putString(KEY_SELECTED, profile.uuid).apply()
    }

    fun delete(profile: Profile) {
        val remaining = profiles().filterNot { it.uuid == profile.uuid }
        save(remaining)
        if (selected()?.uuid == profile.uuid) {
            preferences.edit().putString(KEY_SELECTED, remaining.firstOrNull()?.uuid).apply()
        }
    }

    private fun save(profiles: List<Profile>) {
        val array = JSONArray()
        profiles.forEach { profile ->
            array.put(JSONObject().put("username", profile.username).put("uuid", profile.uuid))
        }
        preferences.edit().putString(KEY_PROFILES, array.toString()).apply()
    }

    companion object {
        private const val KEY_PROFILES = "profiles"
        private const val KEY_SELECTED = "selected"
        private val USERNAME = Regex("[A-Za-z0-9_]{3,16}")
    }
}
