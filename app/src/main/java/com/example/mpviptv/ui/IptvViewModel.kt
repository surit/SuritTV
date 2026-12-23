package com.example.mpviptv.ui

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.mpviptv.data.PlaylistSourceType
import com.example.mpviptv.data.PlaylistStorage
import com.example.mpviptv.data.SavedPlaylist
import com.example.mpviptv.model.IptvChannel
import com.example.mpviptv.parser.M3uParser
import com.example.mpviptv.player.MpvEngineController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

data class IptvScreenState(
    val playlistTitle: String = "No Playlist Loaded",
    val activePlaylist: SavedPlaylist? = null,
    val savedPlaylists: List<SavedPlaylist> = emptyList(),
    val channels: List<IptvChannel> = emptyList(),
    val filteredChannels: List<IptvChannel> = emptyList(),
    val groups: List<String> = listOf("All"),
    val groupCounts: Map<String, Int> = emptyMap(),
    val selectedGroup: String = "All",
    val searchQuery: String = "",
    val activeChannel: IptvChannel? = null,
    val isLoadingPlaylist: Boolean = false,
    val playlistError: String? = null
)

class IptvViewModel(application: Application) : AndroidViewModel(application) {

    val playerController = MpvEngineController(application)
    private val storage = PlaylistStorage(application)

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _uiState = MutableStateFlow(
        IptvScreenState(savedPlaylists = storage.getSavedPlaylists())
    )
    val uiState: StateFlow<IptvScreenState> = _uiState.asStateFlow()

    private var loadJob: Job? = null
    private var crashedUrlFromLastSession: String? = null

    init {
        playerController.initialize()
        crashedUrlFromLastSession = storage.consumeCrashedStreamUrl()
        observePlaybackConfirmation()
        restorePersistedPlaylist()
    }

    private fun observePlaybackConfirmation() {
        viewModelScope.launch {
            playerController.state.collectLatest { pState ->
                val active = _uiState.value.activeChannel ?: return@collectLatest
                if (pState.hasConfirmedPlayback) {
                    storage.confirmPlaybackSuccess(active.streamUrl, active.name)
                } else if (pState.errorMessage != null) {
                    storage.clearPendingPlaybackAttempt()
                }
            }
        }
    }

    fun onAppBackgrounded() {
        playerController.onAppBackgrounded()
    }

    fun onAppForegrounded() {
        playerController.onAppForegrounded()
    }

    private fun restorePersistedPlaylist() {
        val allSaved = storage.getSavedPlaylists()
        val activeId = storage.getActivePlaylistId()
        val target = allSaved.find { it.id == activeId } ?: allSaved.firstOrNull()

        if (target != null) {
            activateSavedPlaylist(target, resumeLastChannel = true)
        }
    }

    fun activateSavedPlaylist(playlist: SavedPlaylist, resumeLastChannel: Boolean = false) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPlaylist = true, playlistError = null) }
            storage.setActivePlaylistId(playlist.id)

            when (playlist.sourceType) {
                PlaylistSourceType.DIRECT_STREAM -> {
                    val streamUrl = playlist.sourceUrl.orEmpty()
                    if (streamUrl.isNotBlank()) {
                        val channel = IptvChannel(
                            id = "stream_${playlist.id}",
                            name = playlist.title,
                            streamUrl = streamUrl,
                            group = "Direct Stream"
                        )
                        applyLoadedChannels(
                            newChannels = listOf(channel),
                            activePlaylist = playlist,
                            preferredChannelUrl = if (resumeLastChannel) storage.getLastChannelUrl() else null,
                            skipAutoPlayIfCrashed = resumeLastChannel && crashedUrlFromLastSession != null
                        )
                    } else {
                        _uiState.update { it.copy(isLoadingPlaylist = false) }
                    }
                }

                PlaylistSourceType.FILE, PlaylistSourceType.URL -> {
                    val cachedText = withContext(Dispatchers.IO) { storage.readCachedContent(playlist) }
                    if (!cachedText.isNullOrBlank()) {
                        val parsed = withContext(Dispatchers.Default) {
                            M3uParser.parse(
                                content = cachedText,
                                sourceUrl = playlist.sourceUrl,
                                fallbackName = playlist.title
                            )
                        }
                        if (parsed.isNotEmpty()) {
                            applyLoadedChannels(
                                newChannels = parsed,
                                activePlaylist = playlist,
                                preferredChannelUrl = if (resumeLastChannel) storage.getLastChannelUrl() else null,
                                skipAutoPlayIfCrashed = resumeLastChannel && crashedUrlFromLastSession != null
                            )
                            return@launch
                        }
                    }

                    if (playlist.sourceType == PlaylistSourceType.URL && !playlist.sourceUrl.isNullOrBlank()) {
                        loadPlaylistFromUrl(playlist.sourceUrl)
                    } else {
                        _uiState.update {
                            it.copy(
                                isLoadingPlaylist = false,
                                playlistError = "Saved playlist file could not be read. Please re-import it."
                            )
                        }
                    }
                }
            }
        }
    }

    fun refreshActiveUrlPlaylist() {
        val current = _uiState.value.activePlaylist ?: return
        val url = current.sourceUrl ?: return
        loadPlaylistFromUrl(url)
    }

    fun deleteSavedPlaylist(playlist: SavedPlaylist) {
        val wasActive = _uiState.value.activePlaylist?.id == playlist.id
        storage.deletePlaylist(playlist.id)
        val remaining = storage.getSavedPlaylists()
        _uiState.update { it.copy(savedPlaylists = remaining) }

        if (wasActive) {
            val next = remaining.firstOrNull()
            if (next != null) {
                activateSavedPlaylist(next, resumeLastChannel = false)
            } else {
                _uiState.update {
                    IptvScreenState(savedPlaylists = emptyList())
                }
            }
        }
    }

    fun loadPlaylistFromUrl(url: String) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return

        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPlaylist = true, playlistError = null) }
            val fallbackName = cleanUrl
                .substringAfterLast('/')
                .substringBefore('?')
                .ifEmpty { "Remote Playlist" }

            try {
                val (rawM3uBody, parsed, isDirectStream) = withContext(Dispatchers.IO) {
                    val lowerPath = cleanUrl.lowercase().substringBefore('?')
                    val isDirectMediaExt = lowerPath.endsWith(".ts") ||
                        lowerPath.endsWith(".mp4") ||
                        lowerPath.endsWith(".mkv") ||
                        lowerPath.endsWith(".mpd") ||
                        lowerPath.endsWith(".flv")

                    if (isDirectMediaExt) {
                        val direct = listOf(
                            IptvChannel(
                                id = "direct_${System.currentTimeMillis()}",
                                name = fallbackName,
                                streamUrl = cleanUrl,
                                group = "Direct Stream"
                            )
                        )
                        return@withContext Triple(null, direct, true)
                    }

                    val request = Request.Builder()
                        .url(cleanUrl)
                        .header("User-Agent", "Mozilla/5.0 (Linux; Android 14)")
                        .build()

                    httpClient.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) {
                            throw IllegalStateException("HTTP ${response.code}: ${response.message}")
                        }

                        val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                        val isBinaryStream = (contentType.startsWith("video/") ||
                            contentType.startsWith("audio/") ||
                            contentType.startsWith("application/octet-stream")) &&
                            !contentType.contains("mpegurl")

                        if (isBinaryStream) {
                            val direct = listOf(
                                IptvChannel(
                                    id = "direct_${System.currentTimeMillis()}",
                                    name = fallbackName,
                                    streamUrl = cleanUrl,
                                    group = "Direct Stream"
                                )
                            )
                            return@withContext Triple(null, direct, true)
                        }

                        val source = response.body?.source()
                        val body = if (source != null) {
                            val maxPeekBytes = 5L * 1024L * 1024L
                            source.request(maxPeekBytes)
                            val readableBytes = minOf(source.buffer.size, maxPeekBytes)
                            source.buffer.clone().readUtf8(readableBytes)
                        } else {
                            ""
                        }

                        val channels = M3uParser.parse(
                            content = body,
                            sourceUrl = cleanUrl,
                            fallbackName = fallbackName
                        )
                        val isSingleDirect = channels.size == 1 && channels.first().streamUrl == cleanUrl
                        Triple(if (isSingleDirect) null else body, channels, isSingleDirect)
                    }
                }

                if (parsed.isEmpty()) {
                    _uiState.update {
                        it.copy(isLoadingPlaylist = false, playlistError = "No valid streams found at URL.")
                    }
                    return@launch
                }

                val saved = withContext(Dispatchers.IO) {
                    storage.savePlaylistContent(
                        title = fallbackName,
                        sourceType = if (isDirectStream) PlaylistSourceType.DIRECT_STREAM else PlaylistSourceType.URL,
                        sourceUrl = cleanUrl,
                        rawContent = rawM3uBody,
                        channelCount = parsed.size
                    )
                }
                applyLoadedChannels(parsed, activePlaylist = saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (cleanUrl.startsWith("http://", ignoreCase = true) ||
                    cleanUrl.startsWith("https://", ignoreCase = true) ||
                    cleanUrl.startsWith("rtmp://", ignoreCase = true) ||
                    cleanUrl.startsWith("rtsp://", ignoreCase = true) ||
                    cleanUrl.startsWith("udp://", ignoreCase = true)
                ) {
                    val direct = listOf(
                        IptvChannel(
                            id = "direct_${System.currentTimeMillis()}",
                            name = fallbackName,
                            streamUrl = cleanUrl,
                            group = "Direct Stream"
                        )
                    )
                    val saved = withContext(Dispatchers.IO) {
                        storage.savePlaylistContent(
                            title = fallbackName,
                            sourceType = PlaylistSourceType.DIRECT_STREAM,
                            sourceUrl = cleanUrl,
                            rawContent = null,
                            channelCount = 1
                        )
                    }
                    applyLoadedChannels(direct, activePlaylist = saved)
                } else {
                    _uiState.update {
                        it.copy(
                            isLoadingPlaylist = false,
                            playlistError = "Failed to load playlist: ${e.message}"
                        )
                    }
                }
            }
        }
    }

    fun loadPlaylistFromUri(uri: Uri) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPlaylist = true, playlistError = null) }
            try {
                val (displayName, text, parsed) = withContext(Dispatchers.IO) {
                    val resolver = getApplication<Application>().contentResolver
                    val name = resolveDisplayName(uri) ?: "Imported Playlist.m3u"
                    val rawText = resolver
                        .openInputStream(uri)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                    val channels = M3uParser.parse(
                        content = rawText,
                        sourceUrl = uri.toString(),
                        fallbackName = name
                    )
                    Triple(name, rawText, channels)
                }

                if (parsed.isEmpty()) {
                    _uiState.update {
                        it.copy(isLoadingPlaylist = false, playlistError = "No valid channels found in selected M3U file.")
                    }
                    return@launch
                }

                val saved = withContext(Dispatchers.IO) {
                    storage.savePlaylistContent(
                        title = displayName,
                        sourceType = PlaylistSourceType.FILE,
                        sourceUrl = null,
                        rawContent = text,
                        channelCount = parsed.size
                    )
                }
                applyLoadedChannels(parsed, activePlaylist = saved)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        isLoadingPlaylist = false,
                        playlistError = "Could not read local M3U/M3U8 file: ${e.message}"
                    )
                }
            }
        }
    }

    private fun resolveDisplayName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index != -1) cursor.getString(index) else null
                } else {
                    null
                }
            }
        }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
    }

    private fun applyLoadedChannels(
        newChannels: List<IptvChannel>,
        activePlaylist: SavedPlaylist,
        preferredChannelUrl: String? = null,
        skipAutoPlayIfCrashed: Boolean = false
    ) {
        val countsByGroup = newChannels.groupingBy { it.group }.eachCount()
        val distinctGroups = listOf("All") + countsByGroup.keys.sorted()
        val allCounts = buildMap {
            put("All", newChannels.size)
            putAll(countsByGroup)
        }

        val recoveryNotice = if (skipAutoPlayIfCrashed) {
            crashedUrlFromLastSession = null
            "Previous stream failed unexpectedly and was skipped. Select any channel to watch."
        } else {
            null
        }

        _uiState.update { state ->
            state.copy(
                playlistTitle = activePlaylist.title,
                activePlaylist = activePlaylist,
                savedPlaylists = storage.getSavedPlaylists(),
                channels = newChannels,
                groups = distinctGroups,
                groupCounts = allCounts,
                selectedGroup = "All",
                searchQuery = "",
                isLoadingPlaylist = false,
                playlistError = recoveryNotice
            )
        }
        recomputeFilteredChannels()

        if (skipAutoPlayIfCrashed) {
            return
        }

        val initialChannel = preferredChannelUrl?.let { savedUrl ->
            newChannels.find { it.streamUrl == savedUrl }
        } ?: newChannels.first()

        selectChannel(initialChannel)
    }

    fun selectChannel(channel: IptvChannel) {
        _uiState.update { it.copy(activeChannel = channel, playlistError = null) }
        if (channel.streamUrl.isNotBlank()) {
            storage.markPlaybackAttempt(channel.streamUrl)
        }
        playerController.playChannel(channel)
    }

    fun playNextChannel() {
        val list = _uiState.value.filteredChannels.ifEmpty { _uiState.value.channels }
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.id == _uiState.value.activeChannel?.id }
        val nextIdx = if (currentIdx == -1 || currentIdx + 1 >= list.size) 0 else currentIdx + 1
        selectChannel(list[nextIdx])
    }

    fun playPreviousChannel() {
        val list = _uiState.value.filteredChannels.ifEmpty { _uiState.value.channels }
        if (list.isEmpty()) return
        val currentIdx = list.indexOfFirst { it.id == _uiState.value.activeChannel?.id }
        val prevIdx = if (currentIdx <= 0) list.lastIndex else currentIdx - 1
        selectChannel(list[prevIdx])
    }

    fun selectGroup(group: String) {
        _uiState.update { it.copy(selectedGroup = group) }
        recomputeFilteredChannels()
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        recomputeFilteredChannels()
    }

    private fun recomputeFilteredChannels() {
        val state = _uiState.value
        val filtered = state.channels.filter { ch ->
            val matchesGroup = state.selectedGroup == "All" || ch.group == state.selectedGroup
            val matchesQuery = state.searchQuery.isBlank() ||
                ch.name.contains(state.searchQuery, ignoreCase = true) ||
                ch.group.contains(state.searchQuery, ignoreCase = true)
            matchesGroup && matchesQuery
        }
        _uiState.update { it.copy(filteredChannels = filtered) }
    }

    override fun onCleared() {
        playerController.destroy()
        super.onCleared()
    }
}
