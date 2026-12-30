package com.ninemroom.app.data

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ServerAddress {
    fun candidates(input: String): List<String> {
        var value = input.trim().trimEnd('/')
        if (value.isBlank()) return emptyList()
        if (value.startsWith("ws://", ignoreCase = true)) {
            value = "http://" + value.substring(5)
        } else if (value.startsWith("wss://", ignoreCase = true)) {
            value = "https://" + value.substring(6)
        }

        if (value.contains("://")) {
            val parsed = value.toHttpUrlOrNull() ?: return emptyList()
            return if (parsed.scheme == "http" || parsed.scheme == "https") {
                listOf(value)
            } else {
                emptyList()
            }
        }

        if (value.any { it.isWhitespace() }) return emptyList()

        val httpCandidate = "http://$value"
        val httpsCandidate = "https://$value"
        val parsed = httpCandidate.toHttpUrlOrNull() ?: return emptyList()
        val host = parsed.host
        val isIpOrLocal = host.equals("localhost", ignoreCase = true) ||
            host.endsWith(".local", ignoreCase = true) ||
            host.endsWith(".lan", ignoreCase = true) ||
            host.contains(":") ||
            host.matches(Regex("^\\d{1,3}(\\.\\d{1,3}){3}$"))
        val hasExplicitNon443Port = parsed.port != 80 && parsed.port != 443
        val explicit80 = value.substringBefore('/').endsWith(":80")

        return if (isIpOrLocal || hasExplicitNon443Port || explicit80) {
            listOf(httpCandidate, httpsCandidate)
        } else {
            listOf(httpsCandidate, httpCandidate)
        }
    }

    fun normalize(input: String): String = candidates(input).firstOrNull().orEmpty()

    fun webSocket(base: String): String = when {
        base.startsWith("https://", ignoreCase = true) -> "wss://" + base.substring(8)
        base.startsWith("http://", ignoreCase = true) -> "ws://" + base.substring(7)
        else -> "ws://$base"
    }
}

class RoomApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build(),
) {
    val httpClient: OkHttpClient = client
    val webSocketClient: OkHttpClient = client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(45, TimeUnit.SECONDS)
        .build()

    suspend fun resolveServerBase(rawInput: String): String = withContext(Dispatchers.IO) {
        val candidates = ServerAddress.candidates(rawInput)
        if (candidates.isEmpty()) {
            throw IllegalArgumentException("服务器地址不合法，请填写域名或 IP（可省略 http:// 或 https://）")
        }
        var lastError: Exception? = null
        for (candidate in candidates) {
            try {
                val request = Request.Builder()
                    .url("$candidate/healthz")
                    .header("Accept", "application/json")
                    .build()
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        lastError = IllegalStateException("服务器健康检查失败（${response.code}）")
                        return@use
                    }
                    val finalUrl = response.request.url.toString().substringBefore('?').trimEnd('/')
                    val resolved = if (finalUrl.endsWith("/healthz", ignoreCase = true)) {
                        finalUrl.dropLast("/healthz".length).trimEnd('/')
                    } else {
                        candidate
                    }
                    return@withContext resolved.ifBlank { candidate }
                }
            } catch (e: Exception) {
                lastError = e
            }
        }
        throw lastError ?: IllegalStateException("无法连接到服务器")
    }

    suspend fun checkHealth(base: String): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$base/healthz")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response -> response.isSuccessful }
    }

    suspend fun probeCapabilities(base: String): Set<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$base/healthz")
                .header("Accept", "application/json")
                .build()
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use emptySet()
                val json = JSONObject(response.body?.string().orEmpty())
                val arr = json.optJSONArray("capabilities") ?: return@use emptySet()
                buildSet {
                    for (i in 0 until arr.length()) {
                        val cap = arr.optString(i).trim()
                        if (cap.isNotBlank()) add(cap)
                    }
                }
            }
        }.getOrDefault(emptySet())
    }

    suspend fun createFriendRoom(base: String, name: String): RoomInfo = withContext(Dispatchers.IO) {
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val body = JSONObject().put("name", name.trim()).toString().toRequestBody(jsonType)
        val request = Request.Builder()
            .url("$base/api/rooms/create")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "创建房间失败（${response.code}）"
                throw IllegalStateException(msg)
            }
            val json = JSONObject(raw)
            RoomInfo(
                code = json.optString("code"),
                name = json.optString("name"),
                exists = true,
                online = 0,
                kind = "user",
                ownerToken = json.optString("ownerToken"),
            )
        }
    }

    suspend fun renameFriendRoom(
        base: String,
        code: String,
        ownerToken: String,
        newName: String,
    ): String = withContext(Dispatchers.IO) {
        val jsonType = "application/json; charset=utf-8".toMediaType()
        val body = JSONObject()
            .put("name", newName.trim())
            .put("ownerToken", ownerToken.trim())
            .toString()
            .toRequestBody(jsonType)
        val request = Request.Builder()
            .url("$base/api/rooms/${Uri.encode(code.trim().lowercase())}/rename")
            .post(body)
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val msg = runCatching { JSONObject(raw).optString("message") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: "修改房间名失败（${response.code}）"
                throw IllegalStateException(msg)
            }
            JSONObject(raw).optString("name", newName.trim())
        }
    }

    suspend fun roomInfo(base: String, code: String): RoomInfo = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("$base/api/rooms/${Uri.encode(code)}")
            .header("Accept", "application/json")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("房间不存在或服务器返回 ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            RoomInfo(
                code = json.optString("code", code),
                name = json.optString("name"),
                exists = json.optBoolean("exists", false),
                online = json.optInt("online", 0),
                kind = json.optString("kind"),
            )
        }
    }

    fun webSocketUrl(base: String, room: String, name: String, clientId: String): String {
        val httpBase = ServerAddress.webSocket(base)
            .replaceFirst("ws://", "http://")
            .replaceFirst("wss://", "https://")
        val url = httpBase.toHttpUrl().newBuilder()
            .addPathSegment("v1")
            .addPathSegment("ws")
            .addQueryParameter("room", room)
            .addQueryParameter("name", name)
            .addQueryParameter("device", "android")
            .addQueryParameter("client", clientId)
            .addQueryParameter("role", "member")
            .build()
            .toString()
        return when {
            url.startsWith("https://") -> "wss://" + url.removePrefix("https://")
            else -> "ws://" + url.removePrefix("http://")
        }
    }
}
