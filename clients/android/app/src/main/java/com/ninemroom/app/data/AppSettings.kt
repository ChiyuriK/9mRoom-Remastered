package com.ninemroom.app.data

import android.content.Context
import java.util.UUID

enum class ThemeMode(val label: String) {
    SYSTEM("跟随系统"),
    LIGHT("日间模式"),
    DARK("夜间模式"),
}

enum class ThemePreset(
    val id: String,
    val label: String,
    val subtitle: String,
    val lightBg: Long,
    val lightAccent: Long,
    val darkAccent: Long,
    val darkBg: Long,
) {
    SAKURA("sakura", "樱雾柔粉", "温柔玫瑰樱，日夜双调", 0xFFFFF7FA, 0xFFD24B7E, 0xFFFFAAD0, 0xFF161115),
    STARRY("starry", "深夜星室", "星海靛青，沉静书房", 0xFFF8F9FF, 0xFF3D5BA9, 0xFFA8C0FF, 0xFF0F131C),
    MATCHA("matcha", "日系纸墨", "暖米松烟，久看不累", 0xFFFAF8F2, 0xFF36694E, 0xFF9CD4B4, 0xFF121613),
    STRATEGY("strategy", "战术黑金", "羊皮勋章金，国策质感", 0xFFFAF7F0, 0xFF8C6216, 0xFFECC373, 0xFF141310),
    ;

    companion object {
        fun fromId(id: String?): ThemePreset =
            entries.firstOrNull { it.id.equals(id, ignoreCase = true) } ?: SAKURA
    }
}

class AppSettings(context: Context) {
    companion object {
        const val DEFAULT_SERVER_URL = "https://9mroom.patchouli.work"
    }

    private val preferences = context.getSharedPreferences("nine_room", Context.MODE_PRIVATE)

    var serverUrl: String
        get() = preferences.getString("server_url", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_SERVER_URL
        set(value) = preferences.edit().putString("server_url", value.trim()).apply()

    var roomCode: String
        get() = preferences.getString("room_code", "").orEmpty()
        set(value) = preferences.edit().putString("room_code", value.trim().lowercase()).apply()

    var roomName: String
        get() = preferences.getString("room_name", "").orEmpty()
        set(value) = preferences.edit().putString("room_name", value.trim()).apply()

    var displayName: String
        get() = preferences.getString("display_name", "").orEmpty()
        set(value) = preferences.edit().putString("display_name", value.trim()).apply()

    var keepOnline: Boolean
        get() = preferences.getBoolean("keep_online", true)
        set(value) = preferences.edit().putBoolean("keep_online", value).apply()

    var keepAliveOnSwipe: Boolean
        get() = preferences.getBoolean("keep_alive_on_swipe", false)
        set(value) = preferences.edit().putBoolean("keep_alive_on_swipe", value).apply()

    var overlayEnabled: Boolean
        get() = preferences.getBoolean("overlay_enabled", true)
        set(value) = preferences.edit().putBoolean("overlay_enabled", value).apply()

    var notifyRoomEvents: Boolean
        get() = preferences.getBoolean("notify_room_events", true)
        set(value) = preferences.edit().putBoolean("notify_room_events", value).apply()

    var notifyFocusDone: Boolean
        get() = preferences.getBoolean("notify_focus_done", true)
        set(value) = preferences.edit().putBoolean("notify_focus_done", value).apply()

    var studyAppReminderEnabled: Boolean
        get() = preferences.getBoolean("study_app_reminder_enabled", true)
        set(value) = preferences.edit().putBoolean("study_app_reminder_enabled", value).apply()

    var dynamicColor: Boolean
        get() = preferences.getBoolean("dynamic_color", false)
        set(value) = preferences.edit().putBoolean("dynamic_color", value).apply()

    var themeMode: ThemeMode
        get() = runCatching {
            ThemeMode.valueOf(
                preferences.getString("theme_mode", ThemeMode.SYSTEM.name).orEmpty(),
            )
        }.getOrDefault(ThemeMode.SYSTEM)
        set(value) = preferences.edit().putString("theme_mode", value.name).apply()

    var themePreset: ThemePreset
        get() = ThemePreset.fromId(preferences.getString("theme_preset", ThemePreset.SAKURA.id))
        set(value) = preferences.edit().putString("theme_preset", value.id).apply()

    var rsipTheme: String
        get() = preferences.getString("rsip_theme", "parchment").orEmpty().ifBlank { "parchment" }
        set(value) = preferences.edit().putString("rsip_theme", value.trim().lowercase()).apply()

    var disciplineGuideDismissed: Boolean
        get() = preferences.getBoolean("discipline_guide_dismissed", false)
        set(value) = preferences.edit().putBoolean("discipline_guide_dismissed", value).apply()

    var immersiveBgMode: String
        get() = preferences.getString("immersive_bg_mode", "twilight").orEmpty().ifBlank { "twilight" }
        set(value) = preferences.edit().putString("immersive_bg_mode", value.trim().lowercase()).apply()

    var immersiveCustomImagePath: String
        get() = preferences.getString("immersive_custom_image_path", "").orEmpty()
        set(value) = preferences.edit().putString("immersive_custom_image_path", value).apply()

    var immersiveDimPercent: Int
        get() = preferences.getInt("immersive_dim_percent", 35).coerceIn(0, 75)
        set(value) = preferences.edit().putInt("immersive_dim_percent", value.coerceIn(0, 75)).apply()

    var immersiveBlurPx: Int
        get() = preferences.getInt("immersive_blur_px", 4).coerceIn(0, 24)
        set(value) = preferences.edit().putInt("immersive_blur_px", value.coerceIn(0, 24)).apply()

    var appIcon: AppIconVariant
        get() = AppIconVariant.fromId(preferences.getString("app_icon", AppIconVariant.STANDARD.id))
        set(value) = preferences.edit().putString("app_icon", value.id).apply()

    var backgroundImagePath: String
        get() = preferences.getString("background_image_path", "").orEmpty()
        set(value) = preferences.edit().putString("background_image_path", value).apply()

    var backgroundOpacity: Float
        get() = preferences.getFloat("background_opacity", 0.24f).coerceIn(0.05f, 0.75f)
        set(value) = preferences.edit().putFloat("background_opacity", value.coerceIn(0.05f, 0.75f)).apply()

    var backgroundBlur: Int
        get() = preferences.getInt("background_blur", 8).coerceIn(0, 24)
        set(value) = preferences.edit().putInt("background_blur", value.coerceIn(0, 24)).apply()

    var ignoredUpdateVersion: String
        get() = preferences.getString("ignored_update_version", "").orEmpty()
        set(value) = preferences.edit().putString("ignored_update_version", value).apply()

    var ignoredUpdateForAppVersion: String
        get() = preferences.getString("ignored_update_for_app_version", "").orEmpty()
        set(value) = preferences.edit()
            .putString("ignored_update_for_app_version", value)
            .apply()

    fun clearIgnoredUpdate() {
        preferences.edit()
            .remove("ignored_update_version")
            .remove("ignored_update_for_app_version")
            .apply()
    }

    var shareApp: Boolean
        get() = preferences.getBoolean("share_app", true)
        set(value) = preferences.edit().putBoolean("share_app", value).apply()

    var shareMusic: Boolean
        get() = preferences.getBoolean("share_music", true)
        set(value) = preferences.edit().putBoolean("share_music", value).apply()

    var mediaWhitelistEnabled: Boolean
        get() = preferences.getBoolean("media_whitelist_enabled", false)
        set(value) = preferences.edit().putBoolean("media_whitelist_enabled", value).apply()

    var mediaWhitelistPackages: Set<String>
        get() = preferences.getStringSet("media_whitelist_packages", emptySet())
            .orEmpty()
            .toSet()
        set(value) = preferences.edit()
            .putStringSet("media_whitelist_packages", value)
            .apply()

    var autoStart: Boolean
        get() = preferences.getBoolean("auto_start", true)
        set(value) = preferences.edit().putBoolean("auto_start", value).apply()

    var autoConnect: Boolean
        get() = preferences.getBoolean("auto_connect", true)
        set(value) = preferences.edit().putBoolean("auto_connect", value).apply()

    var homeRoomCode: String
        get() = preferences.getString("home_room_code", "").orEmpty()
        set(value) = preferences.edit().putString("home_room_code", value.trim().lowercase()).apply()

    var homeRoomName: String
        get() = preferences.getString("home_room_name", "").orEmpty()
        set(value) = preferences.edit().putString("home_room_name", value.trim()).apply()

    fun getRecentServers(): List<String> {
        val hasSaved = preferences.contains("recent_servers_json")
        val raw = preferences.getString("recent_servers_json", "").orEmpty()
        val list = mutableListOf<String>()
        if (raw.isNotBlank()) {
            runCatching {
                val arr = org.json.JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i).trim()
                    if (s.isNotBlank() && list.none { it.equals(s, ignoreCase = true) }) {
                        list += s
                    }
                }
            }
        }
        if (!hasSaved && list.none { it.equals(DEFAULT_SERVER_URL, ignoreCase = true) }) {
            list += DEFAULT_SERVER_URL
        }
        return list.take(5)
    }

    fun recordRecentServer(server: String): List<String> {
        val norm = ServerAddress.normalize(server)
        if (norm.isBlank()) return getRecentServers()
        val list = getRecentServers().filterNot { it.equals(norm, ignoreCase = true) }.toMutableList()
        list.add(0, norm)
        val trimmed = list.take(5)
        val arr = org.json.JSONArray()
        trimmed.forEach { arr.put(it) }
        preferences.edit().putString("recent_servers_json", arr.toString()).apply()
        return trimmed
    }

    fun removeRecentServer(server: String): List<String> {
        val target = server.trim()
        val norm = ServerAddress.normalize(target)
        val remaining = getRecentServers().filterNot {
            it.equals(target, ignoreCase = true) || (norm.isNotBlank() && it.equals(norm, ignoreCase = true))
        }
        val arr = org.json.JSONArray()
        remaining.forEach { arr.put(it) }
        preferences.edit().putString("recent_servers_json", arr.toString()).apply()
        return remaining
    }

    fun getRecentRooms(): List<RecentRoomItem> {
        val raw = preferences.getString("recent_rooms_json", "").orEmpty()
        val list = mutableListOf<RecentRoomItem>()
        if (raw.isNotBlank()) {
            runCatching {
                val arr = org.json.JSONArray(raw)
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val code = obj.optString("code").trim().lowercase()
                    if (code.isNotBlank()) {
                        list += RecentRoomItem(
                            code = code,
                            name = obj.optString("name").trim(),
                            server = obj.optString("server").trim(),
                        )
                    }
                }
            }
        }
        return list.take(6)
    }

    fun recordRecentRoom(code: String, name: String, server: String): List<RecentRoomItem> {
        val c = code.trim().lowercase()
        val s = ServerAddress.normalize(server)
        if (c.isBlank()) return getRecentRooms()
        val list = getRecentRooms()
            .filterNot { it.code.equals(c, ignoreCase = true) && it.server.equals(s, ignoreCase = true) }
            .toMutableList()
        list.add(0, RecentRoomItem(c, name.trim(), s))
        val trimmed = list.take(6)
        saveRecentRoomsList(trimmed)
        return trimmed
    }

    fun removeRecentRoom(code: String, server: String): List<RecentRoomItem> {
        val c = code.trim().lowercase()
        val s = server.trim()
        val normS = ServerAddress.normalize(s)
        val remaining = getRecentRooms().filterNot { item ->
            item.code.equals(c, ignoreCase = true) && (
                s.isBlank() ||
                    item.server.equals(s, ignoreCase = true) ||
                    (normS.isNotBlank() && item.server.equals(normS, ignoreCase = true))
                )
        }
        saveRecentRoomsList(remaining)
        return remaining
    }

    private fun saveRecentRoomsList(items: List<RecentRoomItem>) {
        val arr = org.json.JSONArray()
        items.forEach { item ->
            arr.put(
                org.json.JSONObject()
                    .put("code", item.code)
                    .put("name", item.name)
                    .put("server", item.server),
            )
        }
        preferences.edit().putString("recent_rooms_json", arr.toString()).apply()
    }

    private fun ownerTokenKey(server: String, code: String): String =
        "${ServerAddress.normalize(server).lowercase()}|${code.trim().lowercase()}"

    fun saveRoomOwnerToken(server: String, code: String, token: String) {
        if (code.isBlank() || token.isBlank()) return
        val raw = preferences.getString("friend_room_owner_tokens", "").orEmpty()
        val obj = runCatching { if (raw.isNotBlank()) org.json.JSONObject(raw) else org.json.JSONObject() }
            .getOrElse { org.json.JSONObject() }
        obj.put(ownerTokenKey(server, code), token.trim())
        preferences.edit().putString("friend_room_owner_tokens", obj.toString()).apply()
    }

    fun getRoomOwnerToken(server: String, code: String): String {
        if (server.isBlank() || code.isBlank()) return ""
        val raw = preferences.getString("friend_room_owner_tokens", "").orEmpty()
        if (raw.isBlank()) return ""
        return runCatching {
            org.json.JSONObject(raw).optString(ownerTokenKey(server, code), "")
        }.getOrDefault("")
    }

    var syncServerUrl: String
        get() = preferences.getString("sync_server_url", "").orEmpty()
        set(value) = preferences.edit().putString("sync_server_url", value.trim()).apply()

    fun effectiveSyncServerUrl(fallbackRoomUrl: String): String =
        syncServerUrl.trim().ifBlank { fallbackRoomUrl.trim().ifBlank { serverUrl.trim() } }

    var syncKey: String
        get() = preferences.getString("sync_key", "").orEmpty()
        set(value) = preferences.edit().putString("sync_key", value.trim()).apply()

    var syncUsageEnabled: Boolean
        get() = preferences.getBoolean("sync_usage_enabled", true)
        set(value) = preferences.edit().putBoolean("sync_usage_enabled", value).apply()

    var syncTodosEnabled: Boolean
        get() = preferences.getBoolean("sync_todos_enabled", true)
        set(value) = preferences.edit().putBoolean("sync_todos_enabled", value).apply()

    var syncCtdpEnabled: Boolean
        get() = preferences.getBoolean("sync_ctdp_enabled", true)
        set(value) = preferences.edit().putBoolean("sync_ctdp_enabled", value).apply()

    var syncRsipEnabled: Boolean
        get() = preferences.getBoolean("sync_rsip_enabled", true)
        set(value) = preferences.edit().putBoolean("sync_rsip_enabled", value).apply()

    var usageShowMerged: Boolean
        get() = preferences.getBoolean("usage_show_merged", true)
        set(value) = preferences.edit().putBoolean("usage_show_merged", value).apply()

    var overlayOpacity: Float
        get() = preferences.getFloat("overlay_opacity", 0.9f).coerceIn(0.3f, 1f)
        set(value) = preferences.edit().putFloat("overlay_opacity", value.coerceIn(0.3f, 1f)).apply()

    var overlaySize: Int
        get() = preferences.getInt("overlay_size", 140).coerceIn(80, 180)
        set(value) = preferences.edit().putInt("overlay_size", value.coerceIn(80, 180)).apply()

    var overlayMargin: Int
        get() = preferences.getInt("overlay_margin", 8).coerceIn(4, 24)
        set(value) = preferences.edit().putInt("overlay_margin", value.coerceIn(4, 24)).apply()

    var overlayXFraction: Float
        get() = preferences.getFloat("overlay_x_fraction", -1f)
        set(value) = preferences.edit().putFloat("overlay_x_fraction", value).apply()

    var overlayYFraction: Float
        get() = preferences.getFloat("overlay_y_fraction", -1f)
        set(value) = preferences.edit().putFloat("overlay_y_fraction", value).apply()

    val clientId: String
        get() {
            val existing = preferences.getString("client_id", "").orEmpty()
            if (existing.isNotBlank()) {
                return existing
            }

            val generated = UUID.randomUUID().toString().replace("-", "").take(16)
            preferences.edit().putString("client_id", generated).apply()
            return generated
        }

    fun saveConnection(server: String, room: String, name: String) {
        preferences.edit()
            .putString("server_url", server.trim())
            .putString("room_code", room.trim().lowercase())
            .putString("display_name", name.trim())
            .apply()
    }

    fun saveRoomName(name: String) {
        preferences.edit().putString("room_name", name.trim()).apply()
    }
}
