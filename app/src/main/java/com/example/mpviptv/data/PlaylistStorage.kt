package com.example.mpviptv.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PlaylistSourceType {
    FILE,
    URL,
    DIRECT_STREAM
}

data class SavedPlaylist(
    val id: String,
    val title: String,
    val sourceType: PlaylistSourceType,
    val sourceUrl: String? = null,
    val cachedFileName: String? = null,
    val channelCount: Int = 0,
    val updatedAt: Long = System.currentTimeMillis()
)

class PlaylistStorage(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("surittv_storage", Context.MODE_PRIVATE)
    private val playlistDir = File(appContext.filesDir, "playlists").apply { mkdirs() }

    companion object {
        private const val KEY_PLAYLISTS = "saved_playlists_json"
        private const val KEY_ACTIVE_PLAYLIST_ID = "active_playlist_id"
        private const val KEY_LAST_CHANNEL_URL = "last_channel_url"
        private const val KEY_LAST_CHANNEL_NAME = "last_channel_name"
        private const val KEY_PENDING_CHANNEL_URL = "pending_channel_url"
    }

    fun getSavedPlaylists(): List<SavedPlaylist> {
        val raw = prefs.getString(KEY_PLAYLISTS, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    val typeName = obj.optString("sourceType", PlaylistSourceType.URL.name)
                    val type = runCatching { PlaylistSourceType.valueOf(typeName) }
                        .getOrDefault(PlaylistSourceType.URL)
                    add(
                        SavedPlaylist(
                            id = obj.getString("id"),
                            title = obj.getString("title"),
                            sourceType = type,
                            sourceUrl = obj.optString("sourceUrl").takeIf { it.isNotBlank() },
                            cachedFileName = obj.optString("cachedFileName").takeIf { it.isNotBlank() },
                            channelCount = obj.optInt("channelCount", 0),
                            updatedAt = obj.optLong("updatedAt", 0L)
                        )
                    )
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    private fun persistPlaylists(list: List<SavedPlaylist>) {
        val array = JSONArray()
        list.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("title", item.title)
                put("sourceType", item.sourceType.name)
                put("sourceUrl", item.sourceUrl ?: "")
                put("cachedFileName", item.cachedFileName ?: "")
                put("channelCount", item.channelCount)
                put("updatedAt", item.updatedAt)
            }
            array.put(obj)
        }
        prefs.edit().putString(KEY_PLAYLISTS, array.toString()).apply()
    }

    fun savePlaylistContent(
        title: String,
        sourceType: PlaylistSourceType,
        sourceUrl: String?,
        rawContent: String?,
        channelCount: Int
    ): SavedPlaylist {
        val existing = getSavedPlaylists().toMutableList()
        val matched = when {
            !sourceUrl.isNullOrBlank() -> existing.find { it.sourceUrl == sourceUrl }
            else -> existing.find { it.sourceType == sourceType && it.title.equals(title, ignoreCase = true) }
        }

        val id = matched?.id ?: "pl_${System.currentTimeMillis()}"
        val fileName = if (!rawContent.isNullOrBlank()) {
            val name = matched?.cachedFileName ?: "$id.m3u"
            File(playlistDir, name).writeText(rawContent, Charsets.UTF_8)
            name
        } else {
            matched?.cachedFileName
        }

        val updated = SavedPlaylist(
            id = id,
            title = title,
            sourceType = sourceType,
            sourceUrl = sourceUrl,
            cachedFileName = fileName,
            channelCount = channelCount,
            updatedAt = System.currentTimeMillis()
        )

        existing.removeAll { it.id == id }
        existing.add(0, updated)
        persistPlaylists(existing)
        setActivePlaylistId(id)
        return updated
    }

    fun readCachedContent(playlist: SavedPlaylist): String? {
        val name = playlist.cachedFileName ?: return null
        val file = File(playlistDir, name)
        if (!file.exists()) return null
        return runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
    }

    fun deletePlaylist(playlistId: String) {
        val existing = getSavedPlaylists().toMutableList()
        val target = existing.find { it.id == playlistId }
        if (target?.cachedFileName != null) {
            runCatching { File(playlistDir, target.cachedFileName).delete() }
        }
        existing.removeAll { it.id == playlistId }
        persistPlaylists(existing)

        if (getActivePlaylistId() == playlistId) {
            val nextId = existing.firstOrNull()?.id
            setActivePlaylistId(nextId)
        }
    }

    fun getActivePlaylistId(): String? = prefs.getString(KEY_ACTIVE_PLAYLIST_ID, null)

    fun setActivePlaylistId(id: String?) {
        prefs.edit().putString(KEY_ACTIVE_PLAYLIST_ID, id).apply()
    }

    /**
     * Flushes the attempted stream URL synchronously before native playback begins.
     * If native libmpv crashes, next launch detects this unconfirmed URL and skips it.
     */
    fun markPlaybackAttempt(streamUrl: String) {
        prefs.edit()
            .putString(KEY_PENDING_CHANNEL_URL, streamUrl)
            .commit()
    }

    /**
     * Called only after playback actually starts, preventing broken channels from looping on restart.
     */
    fun confirmPlaybackSuccess(streamUrl: String, name: String) {
        prefs.edit()
            .remove(KEY_PENDING_CHANNEL_URL)
            .putString(KEY_LAST_CHANNEL_URL, streamUrl)
            .putString(KEY_LAST_CHANNEL_NAME, name)
            .apply()
    }

    fun clearPendingPlaybackAttempt() {
        prefs.edit()
            .remove(KEY_PENDING_CHANNEL_URL)
            .apply()
    }

    /**
     * Returns the stream URL if the previous app session crashed mid-stream, and clears it.
     */
    fun consumeCrashedStreamUrl(): String? {
        val crashedUrl = prefs.getString(KEY_PENDING_CHANNEL_URL, null) ?: return null
        val editor = prefs.edit().remove(KEY_PENDING_CHANNEL_URL)
        if (prefs.getString(KEY_LAST_CHANNEL_URL, null) == crashedUrl) {
            editor.remove(KEY_LAST_CHANNEL_URL)
            editor.remove(KEY_LAST_CHANNEL_NAME)
        }
        editor.commit()
        return crashedUrl
    }

    fun getLastChannelUrl(): String? = prefs.getString(KEY_LAST_CHANNEL_URL, null)
}
