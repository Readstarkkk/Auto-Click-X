package com.autoclickx.app

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class PointerType(val label: String) {
    CLICK("Click"),
    SWIPE("Deslizar"),
    PRESS("Pressionar");

    companion object {
        fun from(value: String?): PointerType = entries.firstOrNull { it.name == value } ?: CLICK
    }
}

enum class ExecutionMode { UNIQUE, SEQUENCE }
enum class AppMode { SINGLE, MULTI, REC_CLICK }

data class PointerConfig(
    val id: Int,
    val type: PointerType,
    val durationMs: Long = 1000L,
    val intervalMs: Long = 1000L,
    val customImageUri: String? = null
)

data class RecordingAction(
    val type: PointerType,
    val x1: Float,
    val y1: Float,
    val x2: Float = x1,
    val y2: Float = y1,
    val delayMs: Long = 0L,
    val durationMs: Long = 60L
)

data class SavedRecording(
    val id: String,
    val name: String,
    val createdAt: Long,
    val actions: List<RecordingAction>
)

object AppStore {
    private const val PREFS = "autoclickx_data"
    private const val KEY_POINTERS = "pointers_json"
    private const val KEY_RECORDINGS = "recordings_json"
    private const val KEY_SINGLE_INTERVAL = "single_interval_ms"
    private const val KEY_EXECUTION_MODE = "execution_mode"
    private const val KEY_LAST_LOADED = "last_loaded_recording"
    private const val KEY_PICK_POINTER = "pick_png_pointer"

    private fun prefs(context: android.content.Context) =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)

    fun getSingleInterval(context: android.content.Context): Long =
        prefs(context).getLong(KEY_SINGLE_INTERVAL, 1000L).coerceAtLeast(1L)

    fun setSingleInterval(context: android.content.Context, value: Long) {
        prefs(context).edit().putLong(KEY_SINGLE_INTERVAL, value.coerceIn(1L, 86_400_000L)).apply()
    }

    fun getExecutionMode(context: android.content.Context): ExecutionMode =
        if (prefs(context).getString(KEY_EXECUTION_MODE, "SEQUENCE") == "UNIQUE") ExecutionMode.UNIQUE
        else ExecutionMode.SEQUENCE

    fun setExecutionMode(context: android.content.Context, mode: ExecutionMode) {
        prefs(context).edit().putString(KEY_EXECUTION_MODE, mode.name).apply()
    }

    fun getPointers(context: android.content.Context): MutableList<PointerConfig> {
        val raw = prefs(context).getString(KEY_POINTERS, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            MutableList(array.length()) { index ->
                val item = array.getJSONObject(index)
                PointerConfig(
                    id = item.optInt("id", index + 1),
                    type = PointerType.from(item.optString("type", "CLICK")),
                    durationMs = item.optLong("durationMs", 1000L).coerceIn(1L, 60_000L),
                    intervalMs = item.optLong("intervalMs", 1000L).coerceIn(1L, 86_400_000L),
                    customImageUri = item.optString("customImageUri").takeIf { it.isNotBlank() }
                )
            }
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    fun savePointers(context: android.content.Context, pointers: List<PointerConfig>) {
        val array = JSONArray()
        pointers.forEach { pointer ->
            val item = JSONObject()
                .put("id", pointer.id)
                .put("type", pointer.type.name)
                .put("durationMs", pointer.durationMs)
                .put("intervalMs", pointer.intervalMs)
            pointer.customImageUri?.let { item.put("customImageUri", it) }
            // Deliberadamente não são armazenadas coordenadas X/Y.
            array.put(item)
        }
        prefs(context).edit().putString(KEY_POINTERS, array.toString()).apply()
    }

    fun addPointer(context: android.content.Context, type: PointerType): PointerConfig {
        val pointers = getPointers(context)
        val nextId = (pointers.maxOfOrNull { it.id } ?: 0) + 1
        // 1000 ms é um valor inicial editável. O padrão de 1 s foi confirmado
        // especificamente para Alvo Único e Múltiplos Alvos em Sequência.
        val pointer = PointerConfig(nextId, type, durationMs = 1000L, intervalMs = 1000L)
        pointers.add(pointer)
        savePointers(context, pointers)
        return pointer
    }

    fun updatePointer(context: android.content.Context, updated: PointerConfig) {
        val pointers = getPointers(context).map { if (it.id == updated.id) updated else it }
        savePointers(context, pointers)
    }

    fun removeLastPointer(context: android.content.Context): PointerConfig? {
        val pointers = getPointers(context)
        val removed = pointers.maxByOrNull { it.id } ?: return null
        pointers.remove(removed)
        savePointers(context, pointers)
        return removed
    }

    fun saveRecording(context: android.content.Context, name: String, actions: List<RecordingAction>): SavedRecording {
        val recording = SavedRecording(UUID.randomUUID().toString(), name.trim(), System.currentTimeMillis(), actions.toList())
        val all = getRecordings(context).toMutableList()
        all.add(recording)
        writeRecordings(context, all)
        return recording
    }

    fun getRecordings(context: android.content.Context): List<SavedRecording> {
        val raw = prefs(context).getString(KEY_RECORDINGS, "[]") ?: "[]"
        return try {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.getJSONObject(i)
                    val actionArray = item.optJSONArray("actions") ?: JSONArray()
                    val actions = buildList {
                        for (j in 0 until actionArray.length()) {
                            val a = actionArray.getJSONObject(j)
                            add(
                                RecordingAction(
                                    type = PointerType.from(a.optString("type")),
                                    x1 = a.optDouble("x1", 0.5).toFloat().coerceIn(0f, 1f),
                                    y1 = a.optDouble("y1", 0.5).toFloat().coerceIn(0f, 1f),
                                    x2 = a.optDouble("x2", a.optDouble("x1", 0.5)).toFloat().coerceIn(0f, 1f),
                                    y2 = a.optDouble("y2", a.optDouble("y1", 0.5)).toFloat().coerceIn(0f, 1f),
                                    delayMs = a.optLong("delayMs", 0L).coerceIn(0L, 86_400_000L),
                                    durationMs = a.optLong("durationMs", 60L).coerceIn(1L, 60_000L)
                                )
                            )
                        }
                    }
                    add(
                        SavedRecording(
                            id = item.optString("id"),
                            name = item.optString("name", "Gravação"),
                            createdAt = item.optLong("createdAt", 0L),
                            actions = actions
                        )
                    )
                }
            }.filter { it.id.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun writeRecordings(context: android.content.Context, recordings: List<SavedRecording>) {
        val array = JSONArray()
        recordings.forEach { recording ->
            val actions = JSONArray()
            recording.actions.forEach { action ->
                actions.put(
                    JSONObject()
                        .put("type", action.type.name)
                        .put("x1", action.x1.toDouble())
                        .put("y1", action.y1.toDouble())
                        .put("x2", action.x2.toDouble())
                        .put("y2", action.y2.toDouble())
                        .put("delayMs", action.delayMs)
                        .put("durationMs", action.durationMs)
                )
            }
            array.put(
                JSONObject()
                    .put("id", recording.id)
                    .put("name", recording.name)
                    .put("createdAt", recording.createdAt)
                    .put("actions", actions)
            )
        }
        prefs(context).edit().putString(KEY_RECORDINGS, array.toString()).apply()
    }

    fun setLastLoadedRecording(context: android.content.Context, id: String) {
        prefs(context).edit().putString(KEY_LAST_LOADED, id).apply()
    }

    fun getLastLoadedRecording(context: android.content.Context): SavedRecording? {
        val id = prefs(context).getString(KEY_LAST_LOADED, null) ?: return null
        return getRecordings(context).firstOrNull { it.id == id }
    }

    fun setPointerBeingEdited(context: android.content.Context, id: Int) {
        prefs(context).edit().putInt(KEY_PICK_POINTER, id).apply()
    }

    fun getPointerBeingEdited(context: android.content.Context): Int =
        prefs(context).getInt(KEY_PICK_POINTER, -1)
}
