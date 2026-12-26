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

data class SyncBlobEnvelope(
    val namespace: String,
    val revision: Long,
    val updatedAt: String,
    val updatedBy: String,
    val payload: JSONObject?,
)

data class SyncBlobPutResult(
    val conflict: Boolean,
    val revision: Long,
    val updatedAt: String,
    val serverPayload: JSONObject?,
)

data class HeatmapDayEntry(
    val date: String,
    val totalSeconds: Long,
    val studySeconds: Long,
    val level: Int,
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
        val clamped = days.coerceIn(1, 90)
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

    suspend fun getHeatmap(
        serverUrl: String,
        syncKey: String,
        days: Int = 90,
    ): List<HeatmapDayEntry> = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val clamped = days.coerceIn(7, 90)
        val request = Request.Builder()
            .url("$base/api/sync/heatmap?days=$clamped")
            .header("X-Sync-Key", syncKey.trim())
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404 || !response.isSuccessful) return@withContext emptyList()
            val json = JSONObject(response.body?.string().orEmpty())
            val arr = json.optJSONArray("entries") ?: json.optJSONArray("days") ?: return@withContext emptyList()
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val totalSec = obj.optLong("totalSeconds", 0L).let {
                        if (it > 0L) it else obj.optLong("totalScreenSeconds", 0L)
                    }
                    val studySec = maxOf(
                        obj.optLong("focusSeconds", 0L),
                        obj.optLong("studySeconds", 0L),
                    )
                    add(
                        HeatmapDayEntry(
                            date = obj.optString("date"),
                            totalSeconds = totalSec,
                            studySeconds = studySec,
                            level = obj.optInt("level", 0),
                        ),
                    )
                }
            }
        }
    }

    suspend fun getBlob(
        serverUrl: String,
        syncKey: String,
        namespace: String,
    ): SyncBlobEnvelope? = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val request = Request.Builder()
            .url("$base/api/sync/blobs/$namespace")
            .header("X-Sync-Key", syncKey.trim())
            .get()
            .build()
        client.newCall(request).execute().use { response ->
            if (response.code == 404) return@withContext null
            if (!response.isSuccessful) {
                throw IllegalStateException("拉取 $namespace 失败（${response.code}）")
            }
            val json = JSONObject(response.body?.string().orEmpty())
            SyncBlobEnvelope(
                namespace = json.optString("namespace", namespace),
                revision = json.optLong("revision", 0L),
                updatedAt = json.optString("updatedAt"),
                updatedBy = json.optString("updatedBy"),
                payload = json.optJSONObject("payload"),
            )
        }
    }

    suspend fun putBlob(
        serverUrl: String,
        syncKey: String,
        namespace: String,
        baseRevision: Long,
        deviceId: String,
        payload: JSONObject,
        force: Boolean = false,
    ): SyncBlobPutResult = withContext(Dispatchers.IO) {
        val base = ServerAddress.normalize(serverUrl)
        val body = JSONObject()
            .put("baseRevision", baseRevision)
            .put("force", force)
            .put("deviceId", deviceId)
            .put("payload", payload)
        val request = Request.Builder()
            .url("$base/api/sync/blobs/$namespace")
            .header("X-Sync-Key", syncKey.trim())
            .put(body.toString().toRequestBody(jsonType))
            .build()
        client.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (response.code == 409) {
                val obj = JSONObject(raw)
                val current = obj.optJSONObject("current") ?: obj
                return@withContext SyncBlobPutResult(
                    conflict = true,
                    revision = current.optLong("revision", 0L),
                    updatedAt = current.optString("updatedAt"),
                    serverPayload = current.optJSONObject("payload"),
                )
            }
            if (!response.isSuccessful) {
                throw IllegalStateException("同步 $namespace 失败（${response.code}）")
            }
            val ok = JSONObject(raw)
            SyncBlobPutResult(
                conflict = false,
                revision = ok.optLong("revision", baseRevision + 1),
                updatedAt = ok.optString("updatedAt"),
                serverPayload = null,
            )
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
