package com.ninemroom.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

data class TodoItem(
    val id: Long,
    val title: String,
    val subtasks: List<String> = emptyList(),
    val completed: Boolean = false,
    val pinned: Boolean = false,
    val syncId: String = id.toString(),
    val updatedAt: Long = id,
)

class TodoStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("nine_room_todos", Context.MODE_PRIVATE)
    private val tombstones = loadTombstones()
    private val _items = MutableStateFlow(load())
    val items: StateFlow<List<TodoItem>> = _items.asStateFlow()

    @Volatile
    var onLocalMutation: (() -> Unit)? = null

    init {
        val sampleIds = setOf(1L, 2L, 3L)
        val sampleTitles = setOf(
            "完善 Android 首页",
            "整理同步列表模板",
            "阅读 Material You 指南",
        )
        val remaining = _items.value.filterNot {
            it.id in sampleIds && it.title in sampleTitles
        }
        if (remaining.size != _items.value.size) {
            _items.value = remaining
            persist()
        }
    }

    fun current(): TodoItem? = _items.value
        .filterNot { it.completed }
        .sortedWith(compareByDescending<TodoItem> { it.pinned }.thenBy { it.id })
        .firstOrNull()

    fun add(title: String) {
        if (title.isBlank()) return
        val now = System.currentTimeMillis()
        val syncId = now.toString()
        tombstones.remove(syncId)
        _items.value = listOf(TodoItem(id = now, title = title.trim(), syncId = syncId, updatedAt = now)) + _items.value
        persist(notifyLocal = true)
    }

    fun toggle(id: Long) {
        val now = System.currentTimeMillis()
        _items.value = _items.value.map {
            if (it.id == id) it.copy(completed = !it.completed, updatedAt = now) else it
        }
        persist(notifyLocal = true)
    }

    fun togglePin(id: Long) {
        val now = System.currentTimeMillis()
        _items.value = _items.value.map {
            if (it.id == id) it.copy(pinned = !it.pinned, updatedAt = now) else it
        }
        persist(notifyLocal = true)
    }

    fun delete(id: Long) {
        val target = _items.value.firstOrNull { it.id == id }
        if (target != null) {
            tombstones[target.syncId.lowercase()] = System.currentTimeMillis()
        }
        _items.value = _items.value.filterNot { it.id == id }
        persist(notifyLocal = true)
    }

    fun toSyncPayload(): JSONObject {
        pruneTombstones()
        val arr = JSONArray()
        _items.value.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.syncId)
                    .put("title", item.title)
                    .put("done", item.completed)
                    .put("pinned", item.pinned)
                    .put("createdAt", item.id)
                    .put("updatedAt", item.updatedAt)
                    .put("deletedAt", 0L)
                    .put("subtasks", JSONArray(item.subtasks)),
            )
        }
        tombstones.forEach { (syncId, delAt) ->
            arr.put(
                JSONObject()
                    .put("id", syncId)
                    .put("title", "")
                    .put("done", false)
                    .put("pinned", false)
                    .put("createdAt", 0L)
                    .put("updatedAt", delAt)
                    .put("deletedAt", delAt)
                    .put("subtasks", JSONArray()),
            )
        }
        return JSONObject().put("items", arr)
    }

    /**
     * 按 syncId 双向合并远端与本地待办，支持软删除（deletedAt）。
     * 返回 true 表示本地有远端缺少或更新的条目/删除记录，调用方应回推合并结果。
     */
    fun mergeRemoteSyncPayload(payload: JSONObject): Boolean {
        val arr = payload.optJSONArray("items") ?: return false
        pruneTombstones()
        val now = System.currentTimeMillis()
        val cutoff = now - TOMBSTONE_TTL_MS

        val localActive = _items.value.associateBy { it.syncId.lowercase() }
        val remoteActive = linkedMapOf<String, TodoItem>()
        val remoteTombstones = linkedMapOf<String, Long>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val rawId = obj.opt("id")?.toString()?.trim().orEmpty()
            val createdAt = obj.optLong("createdAt", 0L).takeIf { it > 0L }
                ?: rawId.toLongOrNull()
                ?: (now + i)
            val syncId = rawId.ifBlank { createdAt.toString() }
            val key = syncId.lowercase()
            val deletedAt = obj.optLong("deletedAt", 0L)
            if (deletedAt > 0L) {
                if (deletedAt >= cutoff) {
                    remoteTombstones[key] = maxOf(remoteTombstones[key] ?: 0L, deletedAt)
                }
                continue
            }

            val title = obj.optString("title").trim()
            if (title.isBlank()) continue
            val updatedAt = obj.optLong("updatedAt", 0L).takeIf { it > 0L } ?: createdAt
            val done = if (obj.has("done")) obj.optBoolean("done") else obj.optBoolean("completed")
            val pinned = obj.optBoolean("pinned")
            val subtasks = mutableListOf<String>()
            val subArr = obj.optJSONArray("subtasks")
            if (subArr != null) {
                for (j in 0 until subArr.length()) {
                    val sub = subArr.opt(j)
                    val text = when (sub) {
                        is JSONObject -> sub.optString("title")
                        else -> sub?.toString().orEmpty()
                    }
                    if (text.isNotBlank()) subtasks += text
                }
            }
            val uiId = localActive[key]?.id ?: (syncId.toLongOrNull() ?: createdAt)
            remoteActive[key] = TodoItem(
                id = uiId,
                title = title,
                subtasks = subtasks,
                completed = done,
                pinned = pinned,
                syncId = syncId,
                updatedAt = updatedAt,
            )
        }

        val allKeys = linkedSetOf<String>().apply {
            addAll(localActive.keys)
            addAll(tombstones.keys)
            addAll(remoteActive.keys)
            addAll(remoteTombstones.keys)
        }

        val mergedActive = mutableListOf<TodoItem>()
        val mergedTombstones = linkedMapOf<String, Long>()
        var localNeedsPush = false

        for (key in allKeys) {
            val locItem = localActive[key]
            val locDel = tombstones[key] ?: 0L
            val locTs = maxOf(locItem?.updatedAt ?: 0L, locDel)
            val hasLoc = locItem != null || locDel > 0L

            val remItem = remoteActive[key]
            val remDel = remoteTombstones[key] ?: 0L
            val remTs = maxOf(remItem?.updatedAt ?: 0L, remDel)
            val hasRem = remItem != null || remDel > 0L

            val useLocal = when {
                hasLoc && !hasRem -> {
                    localNeedsPush = true
                    true
                }
                !hasLoc && hasRem -> false
                locTs > remTs -> {
                    localNeedsPush = true
                    true
                }
                remTs > locTs -> false
                locDel > 0L && remDel == 0L -> {
                    localNeedsPush = true
                    true
                }
                else -> false
            }

            if (useLocal) {
                if (locDel > 0L && (locItem == null || locDel >= locItem.updatedAt)) {
                    mergedTombstones[key] = locDel
                } else if (locItem != null) {
                    mergedActive += locItem
                }
            } else {
                if (remDel > 0L && (remItem == null || remDel >= remItem.updatedAt)) {
                    mergedTombstones[key] = remDel
                } else if (remItem != null) {
                    mergedActive += remItem
                }
            }
        }

        tombstones.clear()
        tombstones.putAll(mergedTombstones)
        _items.value = mergedActive.sortedWith(
            compareByDescending<TodoItem> { it.pinned }.thenByDescending { it.id },
        )
        persist(notifyLocal = false)
        return localNeedsPush
    }

    private fun pruneTombstones() {
        val cutoff = System.currentTimeMillis() - TOMBSTONE_TTL_MS
        tombstones.entries.removeAll { it.value < cutoff }
    }

    private fun persist(notifyLocal: Boolean = false) {
        pruneTombstones()
        val array = JSONArray()
        _items.value.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("syncId", item.syncId)
                    .put("title", item.title)
                    .put("completed", item.completed)
                    .put("pinned", item.pinned)
                    .put("updatedAt", item.updatedAt)
                    .put("subtasks", JSONArray(item.subtasks)),
            )
        }
        val tombObj = JSONObject()
        tombstones.forEach { (k, v) -> tombObj.put(k, v) }
        preferences.edit()
            .putString("items", array.toString())
            .putString("tombstones", tombObj.toString())
            .apply()
        if (notifyLocal) onLocalMutation?.invoke()
    }

    private fun loadTombstones(): MutableMap<String, Long> {
        val raw = preferences.getString("tombstones", "").orEmpty()
        if (raw.isBlank()) return linkedMapOf()
        val cutoff = System.currentTimeMillis() - TOMBSTONE_TTL_MS
        val map = linkedMapOf<String, Long>()
        runCatching {
            val obj = JSONObject(raw)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optLong(k, 0L)
                if (v >= cutoff) map[k.lowercase()] = v
            }
        }
        return map
    }

    private fun load(): List<TodoItem> {
        val raw = preferences.getString("items", "").orEmpty()
        if (raw.isBlank()) return emptyList()
        return try {
            val array = JSONArray(raw)
            buildList {
                for (index in 0 until array.length()) {
                    val json = array.optJSONObject(index) ?: continue
                    val subtasks = mutableListOf<String>()
                    val subtaskArray = json.optJSONArray("subtasks")
                    if (subtaskArray != null) {
                        for (subIndex in 0 until subtaskArray.length()) {
                            subtasks += subtaskArray.optString(subIndex)
                        }
                    }
                    val id = json.optLong("id")
                    val syncId = json.optString("syncId").ifBlank { id.toString() }
                    val updatedAt = json.optLong("updatedAt", 0L).takeIf { it > 0L } ?: id
                    add(
                        TodoItem(
                            id = id,
                            title = json.optString("title"),
                            subtasks = subtasks,
                            completed = json.optBoolean("completed"),
                            pinned = json.optBoolean("pinned"),
                            syncId = syncId,
                            updatedAt = updatedAt,
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    companion object {
        private const val TOMBSTONE_TTL_MS = 30L * 24L * 3600L * 1000L
    }
}
