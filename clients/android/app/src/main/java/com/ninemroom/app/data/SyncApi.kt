package com.ninemroom.app.data

import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

data class SyncDeviceInfo(
    val deviceId: String,
    val deviceType: String,
    val deviceName: String,
    val lastSeenAt: String,
)

data class SyncSpaceOverview(
    val valid: Boolean,
    val createdAt: String,
    val updatedAt: String,
    val devices: List<SyncDeviceInfo>,
    val namespaces: List<String>,
)

data class RemoteUsageApp(
    val appId: String,
    val name: String,
    val category: String,
    val seconds: Long,
)

data class RemoteUsageDailyEntry(
    val date: String,
    val deviceId: String,
    val deviceType: String,
    val deviceName: String,
    val totalSeconds: Long,
    val categories: Map<String, Long>,
    val topApps: List<RemoteUsageApp>,
    val updatedAt: String,
)

class SyncApi(
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build(),
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    suspend fun createSpace(
        serverUrl: String,
        deviceId: String,
        deviceName: String = defaultDeviceName(),
    ): String = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val payload = JSONObject()
            .put("deviceId", deviceId)
            .put("deviceType", "android")
            .put("deviceName", deviceName)
        val request = Request.Builder()
            .url("$base/api/sync/spaces")
            .post(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("服务器返回 ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            json.optString("syncKey")
        }
    }

    suspend fun getOverview(
        serverUrl: String,
        syncKey: String,
    ): SyncSpaceOverview? = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val request = Request.Builder()
            .url("$base/api/sync/spaces/me")
            .header("X-Sync-Key", syncKey.trim())
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 401) return@withContext null
            if (!response.isSuccessful) {
                throw IllegalStateException("服务器返回 ${response.code}")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val devicesArr = json.optJSONArray("devices") ?: JSONArray()
            val devices = buildList {
                for (i in 0 until devicesArr.length()) {
                    val obj = devicesArr.optJSONObject(i) ?: continue
                    add(
                        SyncDeviceInfo(
                            deviceId = obj.optString("deviceId"),
                            deviceType = obj.optString("deviceType"),
                            deviceName = obj.optString("deviceName"),
                            lastSeenAt = obj.optString("lastSeenAt"),
                        ),
                    )
                }
            }
            val nsArr = json.optJSONArray("namespaces") ?: JSONArray()
            val namespaces = buildList {
                for (i in 0 until nsArr.length()) {
                    val ns = nsArr.optString(i)
                    if (ns.isNotBlank()) add(ns)
                }
            }
            SyncSpaceOverview(
                valid = json.optBoolean("valid", false),
                createdAt = json.optString("createdAt"),
                updatedAt = json.optString("updatedAt"),
                devices = devices,
                namespaces = namespaces,
            )
        }
    }

    suspend fun putUsageDaily(
        serverUrl: String,
        syncKey: String,
        date: String,
        deviceId: String,
        summary: LocalUsageSummary,
        deviceName: String = defaultDeviceName(),
    ) = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val categoriesObj = JSONObject()
        summary.categories.forEach { cat ->
            categoriesObj.put(cat.category, cat.seconds)
        }
        val appsArr = JSONArray()
        summary.topApps.take(30).forEach { app ->
            appsArr.put(
                JSONObject()
                    .put("appId", app.appId)
                    .put("name", app.name)
                    .put("category", app.category)
                    .put("seconds", app.seconds),
            )
        }
        val payload = JSONObject()
            .put("deviceId", deviceId)
            .put("deviceType", "android")
            .put("deviceName", deviceName)
            .put("totalSeconds", summary.totalSeconds)
            .put("categories", categoriesObj)
            .put("topApps", appsArr)

        val request = Request.Builder()
            .url("$base/api/sync/usage/daily/$date")
            .header("X-Sync-Key", syncKey.trim())
            .put(payload.toString().toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("同步上传失败（${response.code}）")
            }
        }
    }

    suspend fun getUsageDaily(
        serverUrl: String,
        syncKey: String,
        days: Int = 7,
    ): List<RemoteUsageDailyEntry> = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val clamped = days.coerceIn(1, 30)
        val request = Request.Builder()
            .url("$base/api/sync/usage/daily?days=$clamped")
            .header("X-Sync-Key", syncKey.trim())
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("拉取汇总失败（${response.code}）")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            val entriesArr = json.optJSONArray("entries") ?: JSONArray()
            buildList {
                for (i in 0 until entriesArr.length()) {
                    val obj = entriesArr.optJSONObject(i) ?: continue
                    val catsObj = obj.optJSONObject("categories") ?: JSONObject()
                    val cats = mutableMapOf<String, Long>()
                    val keys = catsObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        cats[k] = catsObj.optLong(k, 0L)
                    }
                    val appsArr = obj.optJSONArray("topApps") ?: JSONArray()
                    val apps = buildList {
                        for (j in 0 until appsArr.length()) {
                            val appObj = appsArr.optJSONObject(j) ?: continue
                            add(
                                RemoteUsageApp(
                                    appId = appObj.optString("appId"),
                                    name = appObj.optString("name"),
                                    category = appObj.optString("category", "other"),
                                    seconds = appObj.optLong("seconds", 0L),
                                ),
                            )
                        }
                    }
                    add(
                        RemoteUsageDailyEntry(
                            date = obj.optString("date"),
                            deviceId = obj.optString("deviceId"),
                            deviceType = obj.optString("deviceType"),
                            deviceName = obj.optString("deviceName"),
                            totalSeconds = obj.optLong("totalSeconds", 0L),
                            categories = cats,
                            topApps = apps,
                            updatedAt = obj.optString("updatedAt"),
                        ),
                    )
                }
            }
        }
    }

    companion object {
        fun defaultDeviceName(): String {
            val brand = Build.BRAND.orEmpty().trim()
            val model = Build.MODEL.orEmpty().trim()
            return when {
                model.isBlank() -> "Android"
                brand.isBlank() || model.startsWith(brand, ignoreCase = true) -> model
                else -> "$brand $model"
            }.take(48)
        }
    }
}
