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
)

class TodoStore(context: Context) {
    private val preferences = context.applicationContext
        .getSharedPreferences("nine_room_todos", Context.MODE_PRIVATE)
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
        val id = System.currentTimeMillis()
        _items.value = listOf(TodoItem(id, title.trim())) + _items.value
        persist(notifyLocal = true)
    }

    fun toggle(id: Long) {
        _items.value = _items.value.map {
            if (it.id == id) it.copy(completed = !it.completed) else it
        }
        persist(notifyLocal = true)
    }

    fun togglePin(id: Long) {
        _items.value = _items.value.map {
            if (it.id == id) it.copy(pinned = !it.pinned) else it
        }
        persist(notifyLocal = true)
    }

    fun delete(id: Long) {
        _items.value = _items.value.filterNot { it.id == id }
        persist(notifyLocal = true)
    }

    fun toSyncPayload(): JSONObject {
        val arr = JSONArray()
        _items.value.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id.toString())
                    .put("title", item.title)
                    .put("done", item.completed)
                    .put("pinned", item.pinned)
                    .put("createdAt", item.id)
                    .put("subtasks", JSONArray(item.subtasks)),
            )
        }
        return JSONObject().put("items", arr)
    }

    fun applyRemoteSyncPayload(payload: JSONObject) {
        val arr = payload.optJSONArray("items") ?: return
        val parsed = buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isBlank()) continue
                val rawId = obj.opt("id")
                val id = when (rawId) {
                    is Number -> rawId.toLong()
                    is String -> rawId.toLongOrNull() ?: obj.optLong("createdAt", System.currentTimeMillis() + i)
                    else -> obj.optLong("createdAt", System.currentTimeMillis() + i)
                }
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
                add(TodoItem(id = id, title = title, subtasks = subtasks, completed = done, pinned = pinned))
            }
        }
        _items.value = parsed
        persist(notifyLocal = false)
    }

    private fun persist(notifyLocal: Boolean = false) {
        val array = JSONArray()
        _items.value.forEach { item ->
            array.put(
                JSONObject()
                    .put("id", item.id)
                    .put("title", item.title)
                    .put("completed", item.completed)
                    .put("pinned", item.pinned)
                    .put("subtasks", JSONArray(item.subtasks)),
            )
        }
        preferences.edit().putString("items", array.toString()).apply()
        if (notifyLocal) onLocalMutation?.invoke()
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
                    add(
                        TodoItem(
                            id = json.optLong("id"),
                            title = json.optString("title"),
                            subtasks = subtasks,
                            completed = json.optBoolean("completed"),
                            pinned = json.optBoolean("pinned"),
                        ),
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
