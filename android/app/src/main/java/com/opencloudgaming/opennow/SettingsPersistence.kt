package com.opencloudgaming.opennow

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.decodeFromJsonElement

internal typealias SettingsEditor = ((AppSettings) -> AppSettings) -> Unit

// A newer enum choice or an absent optional value must not reset the entire account's preferences.
// Keep this tolerance local to on-device settings. Imports and network messages stay strict.
private val settingsJson = Json(OpenNowJson) { coerceInputValues = true }

internal fun decodeStoredSettings(raw: String): AppSettings? {
    runCatching { settingsJson.decodeFromString<AppSettings>(raw) }.getOrNull()?.let { return it }
    val source = runCatching { settingsJson.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: return null
    // Rare recovery path. Preserve valid sections, including known fields within a broken
    // stream or controller section, instead of replacing favorites, layouts and preferences.
    fun readable(value: JsonObject) = runCatching {
        settingsJson.decodeFromJsonElement<AppSettings>(value)
    }.getOrNull()
    val recovered = source.mapNotNull { (key, value) ->
        if (readable(JsonObject(mapOf(key to value))) != null) return@mapNotNull key to value
        val obj = value as? JsonObject ?: return@mapNotNull null
        val fields = obj.filter { (name, field) ->
            readable(JsonObject(mapOf(key to JsonObject(mapOf(name to field))))) != null
        }
        if (fields.isEmpty()) null else key to JsonObject(fields)
    }
    return if (recovered.isEmpty()) null else readable(JsonObject(recovered.toMap()))
}

/**
 * One synchronous state owner. Encoding and file I/O happen on the serial dispatcher.
 * Scheduling from the mutation itself covers edits before the first dispatcher turn.
 * At most one pending write is queued, even during a continuous slider drag.
 */
internal class SettingsPersistence(
    initial: AppSettings,
    dispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val write: (AppSettings) -> Boolean,
) {
    private val lock = Any()
    private val serial = dispatcher.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + serial)
    private val state = MutableStateFlow(initial)
    val settings: StateFlow<AppSettings> = state
    private var revision = 0L
    private var saved = 0L
    private var queued = false

    fun update(transform: (AppSettings) -> AppSettings) = synchronized(lock) {
        val next = transform(state.value).withCurrentStreamPresentationDefaults().normalizedForAndroid()
        if (next != state.value) {
            revision++
            state.value = next
        }
        schedule()
    }

    fun retryPending() = synchronized(lock) { schedule() }

    private fun schedule() {
        if (queued || saved == revision) return
        queued = true
        scope.launch {
            synchronized(lock) { queued = false }
            writeLatest()
        }
    }

    private fun persist(value: AppSettings): Boolean = try {
        write(value)
    } catch (_: Exception) {
        // Never include settings JSON, file contents or proxy credentials in logs.
        false
    }

    private fun writeLatest(): Boolean {
        val target: Long
        val snapshot: AppSettings
        synchronized(lock) {
            if (saved == revision) return true
            target = revision
            snapshot = state.value
        }
        if (!persist(snapshot)) return false
        synchronized(lock) { saved = target }
        return true
    }

    suspend fun flush(): Boolean = withContext(serial) { writeLatest() }

    suspend fun restore(next: AppSettings): Boolean {
        val expected = synchronized(lock) { revision }
        val normalized = next.withCurrentStreamPresentationDefaults().normalizedForAndroid()
            .normalizingGameTouchLayouts()
        return withContext(serial + NonCancellable) {
            // A later explicit edit wins, including an edit while the backup was being written.
            if (synchronized(lock) { revision != expected } || !persist(normalized)) return@withContext false
            synchronized(lock) {
                if (revision != expected) {
                    schedule()
                    false
                } else {
                    saved = ++revision
                    state.value = normalized
                    true
                }
            }
        }
    }
}
