package com.example.mpviptv.player

import android.content.Context
import android.net.Uri
import android.view.SurfaceHolder
import com.example.mpviptv.model.IptvChannel
import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VideoAspectMode(val label: String) {
    FIT("Fit"),
    ZOOM("Zoom"),
    STRETCH("Stretch")
}

data class PlayerUiState(
    val isInitialized: Boolean = false,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val isMuted: Boolean = false,
    val hasConfirmedPlayback: Boolean = false,
    val videoResolution: String = "",
    val aspectMode: VideoAspectMode = VideoAspectMode.FIT,
    val errorMessage: String? = null
)

class MpvEngineController(context: Context) : MPVLib.EventObserver {

    private val appContext = context.applicationContext
    private val controllerScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var mpvLib: MPVLib? = null

    @Volatile
    private var surfaceAttached = false

    @Volatile
    private var isBackgrounded = false

    private var wasPlayingBeforeBackground = false
    private var pendingChannel: IptvChannel? = null
    private var currentChannel: IptvChannel? = null
    private var retryJob: Job? = null

    @Volatile
    private var retryAttempt = 0

    @Volatile
    private var awaitingStartEvent = false

    @Volatile
    private var playbackStartedForCurrentAttempt = false

    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    companion object {
        private const val DESKTOP_MPV_USER_AGENT = "libmpv"
        private const val BROWSER_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        private val SUPPORTED_SCHEMES = setOf(
            "http", "https", "rtmp", "rtmps", "rtsp", "rtsps", "udp", "rtp", "mms", "mmsh", "mmst", "file", "content"
        )
    }

    private inline fun <T> safeMpv(block: (MPVLib) -> T): T? {
        val mpv = mpvLib ?: return null
        return try {
            block(mpv)
        } catch (_: Throwable) {
            null
        }
    }

    fun initialize() {
        // Deferred until attachSurface() so a valid ANativeWindow exists before GPU init
    }

    private fun initializeWithSurface(holder: SurfaceHolder): MPVLib? {
        mpvLib?.let { return it }

        return try {
            val mpv = MPVLib.create(appContext)
            if (mpv == null) {
                _state.update { it.copy(errorMessage = "Video engine failed to initialize on this device.") }
                return null
            }

            // Video & GPU rendering
            mpv.setOptionString("profile", "fast")
            mpv.setOptionString("vo", "gpu")
            mpv.setOptionString("gpu-context", "android")
            mpv.setOptionString("opengl-es", "yes")
            mpv.setOptionString("hwdec", "mediacodec-copy,mediacodec,no")

            // Audio compatibility
            mpv.setOptionString("ao", "audiotrack")
            mpv.setOptionString("audio-channels", "auto-safe")
            mpv.setOptionString("ad-lavc-downmix", "yes")

            // Universal TLS, proxy, and live HLS/MPEG-TS network resilience
            mpv.setOptionString("tls-verify", "no")
            mpv.setOptionString("network-timeout", "20")
            mpv.setOptionString(
                "demuxer-lavf-o",
                "protocol_whitelist=[file,http,https,tcp,tls,crypto,data,hls,applehttp]," +
                    "http_persistent=0,reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,tls_verify=0"
            )
            mpv.setOptionString(
                "stream-lavf-o",
                "reconnect=1,reconnect_streamed=1,reconnect_delay_max=5,tls_verify=0"
            )
            mpv.setOptionString("demuxer-lavf-hacks", "yes")
            mpv.setOptionString("demuxer-lavf-analyzeduration", "5")
            mpv.setOptionString("demuxer-lavf-probesize", "5000000")

            // Buffering & HLS bitrate selection
            mpv.setOptionString("cache", "yes")
            mpv.setOptionString("demuxer-max-bytes", "32MiB")
            mpv.setOptionString("demuxer-max-back-bytes", "16MiB")
            mpv.setOptionString("demuxer-readahead-secs", "20")
            mpv.setOptionString("hls-bitrate", "max")
            mpv.setOptionString("user-agent", BROWSER_USER_AGENT)

            mpv.attachSurface(holder.surface)
            val frame = holder.surfaceFrame
            if (frame.width() > 0 && frame.height() > 0) {
                mpv.setOptionString("android-surface-size", "${frame.width()}x${frame.height()}")
            }

            mpv.init()

            mpv.addObserver(this)
            mpv.observeProperty("pause", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("paused-for-cache", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("core-idle", MPVLib.MpvFormat.MPV_FORMAT_FLAG)
            mpv.observeProperty("video-params/w", MPVLib.MpvFormat.MPV_FORMAT_INT64)
            mpv.observeProperty("video-params/h", MPVLib.MpvFormat.MPV_FORMAT_INT64)

            mpvLib = mpv
            _state.update { it.copy(isInitialized = true, errorMessage = null) }
            mpv
        } catch (t: Throwable) {
            _state.update {
                it.copy(
                    isInitialized = false,
                    isBuffering = false,
                    errorMessage = "Player init error: ${t.message ?: t.javaClass.simpleName}"
                )
            }
            null
        }
    }

    fun attachSurface(holder: SurfaceHolder) {
        val existing = mpvLib
        if (existing == null) {
            val created = initializeWithSurface(holder) ?: return
            surfaceAttached = true
            safeMpv { created.setPropertyString("vo", "gpu") }
        } else {
            safeMpv {
                existing.attachSurface(holder.surface)
                val frame = holder.surfaceFrame
                if (frame.width() > 0 && frame.height() > 0) {
                    existing.setPropertyString("android-surface-size", "${frame.width()}x${frame.height()}")
                }
                existing.setPropertyString("vo", "gpu")
            }
            surfaceAttached = true
        }

        pendingChannel?.let { channel ->
            pendingChannel = null
            playChannel(channel)
            return
        }

        if (!isBackgrounded && wasPlayingBeforeBackground && _state.value.errorMessage == null) {
            wasPlayingBeforeBackground = false
            safeMpv { it.setPropertyBoolean("pause", false) }
        }
    }

    fun updateSurfaceSize(width: Int, height: Int) {
        if (!_state.value.isInitialized || !surfaceAttached) return
        if (width > 0 && height > 0) {
            safeMpv { it.setPropertyString("android-surface-size", "${width}x${height}") }
        }
    }

    fun detachSurface() {
        if (!_state.value.isInitialized) return
        surfaceAttached = false
        safeMpv {
            it.setPropertyString("vo", "null")
            it.detachSurface()
        }
    }

    /**
     * Pauses playback and audio immediately when the app is minimized or closed so nothing plays in the background.
     */
    fun onAppBackgrounded() {
        isBackgrounded = true
        retryJob?.cancel()
        val currentlyActive = _state.value.isPlaying || _state.value.isBuffering
        if (currentlyActive) {
            wasPlayingBeforeBackground = true
        }
        safeMpv {
            it.setPropertyBoolean("pause", true)
        }
        _state.update { it.copy(isPlaying = false, isBuffering = false) }
    }

    /**
     * Restores playback state when the user returns to the foreground.
     */
    fun onAppForegrounded() {
        isBackgrounded = false
        if (wasPlayingBeforeBackground && surfaceAttached && _state.value.errorMessage == null) {
            wasPlayingBeforeBackground = false
            safeMpv { it.setPropertyBoolean("pause", false) }
        }
    }

    fun playChannel(channel: IptvChannel) {
        retryJob?.cancel()
        currentChannel = channel

        val parsed = parseStreamAndPipeHeaders(channel.streamUrl)
        if (!isValidStreamUrl(parsed.cleanUrl)) {
            awaitingStartEvent = false
            playbackStartedForCurrentAttempt = false
            safeMpv {
                it.command(arrayOf("stop"))
                it.setPropertyBoolean("pause", true)
            }
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    hasConfirmedPlayback = false,
                    videoResolution = "",
                    errorMessage = "Channel unavailable: missing or invalid stream link."
                )
            }
            return
        }

        val mpv = mpvLib
        if (mpv == null || !_state.value.isInitialized || !surfaceAttached) {
            pendingChannel = channel
            return
        }

        retryAttempt = 0
        loadChannelInternal(mpv, channel, parsed, useDesktopMpvFallback = false)
    }

    private fun isValidStreamUrl(url: String): Boolean {
        if (url.isBlank()) return false
        val scheme = runCatching { Uri.parse(url).scheme?.lowercase() }.getOrNull()
        return !scheme.isNullOrBlank() && scheme in SUPPORTED_SCHEMES
    }

    private fun loadChannelInternal(
        mpv: MPVLib,
        channel: IptvChannel,
        parsed: ParsedStreamTarget,
        useDesktopMpvFallback: Boolean
    ) {
        val effectiveUserAgent = when {
            !parsed.userAgent.isNullOrBlank() -> parsed.userAgent
            !channel.userAgent.isNullOrBlank() -> channel.userAgent
            useDesktopMpvFallback -> DESKTOP_MPV_USER_AGENT
            else -> BROWSER_USER_AGENT
        }
        val effectiveReferrer = parsed.referrer ?: channel.referrer ?: ""
        val effectiveOrigin = parsed.origin ?: deriveOrigin(effectiveReferrer)

        awaitingStartEvent = true
        playbackStartedForCurrentAttempt = false

        _state.update {
            it.copy(
                isBuffering = !isBackgrounded,
                hasConfirmedPlayback = false,
                errorMessage = null,
                videoResolution = ""
            )
        }

        val dispatched = safeMpv {
            it.setPropertyString("user-agent", effectiveUserAgent)
            it.setPropertyString("referrer", effectiveReferrer)

            if (useDesktopMpvFallback && parsed.origin == null && effectiveReferrer.isEmpty()) {
                it.setPropertyString("http-header-fields", "")
            } else {
                val headerFields = buildList {
                    add("X-Requested-With: XMLHttpRequest")
                    if (!effectiveOrigin.isNullOrBlank()) {
                        add("Origin: $effectiveOrigin")
                    }
                }.joinToString(",")
                it.setPropertyString("http-header-fields", headerFields)
            }

            it.command(arrayOf("loadfile", parsed.cleanUrl, "replace"))
            it.setPropertyBoolean("pause", isBackgrounded)
            true
        } ?: false

        if (!dispatched) {
            awaitingStartEvent = false
            _state.update {
                it.copy(
                    isBuffering = false,
                    isPlaying = false,
                    hasConfirmedPlayback = false,
                    errorMessage = "Channel unavailable: stream could not be opened."
                )
            }
        }
    }

    private data class ParsedStreamTarget(
        val cleanUrl: String,
        val userAgent: String? = null,
        val referrer: String? = null,
        val origin: String? = null
    )

    private fun parseStreamAndPipeHeaders(rawUrl: String): ParsedStreamTarget {
        val trimmed = rawUrl.trim()
        val pipeIndex = trimmed.indexOf('|')
        if (pipeIndex == -1) {
            return ParsedStreamTarget(cleanUrl = trimmed)
        }

        val baseUrl = trimmed.substring(0, pipeIndex).trim()
        val paramPart = trimmed.substring(pipeIndex + 1)
        var ua: String? = null
        var ref: String? = null
        var origin: String? = null

        paramPart.split('&').forEach { pair ->
            val eqIdx = pair.indexOf('=')
            if (eqIdx > 0) {
                val key = pair.substring(0, eqIdx).trim().lowercase()
                val value = Uri.decode(pair.substring(eqIdx + 1).trim())
                when (key) {
                    "user-agent", "user_agent", "useragent" -> ua = value
                    "referer", "referrer" -> ref = value
                    "origin" -> origin = value
                }
            }
        }
        return ParsedStreamTarget(
            cleanUrl = baseUrl,
            userAgent = ua,
            referrer = ref,
            origin = origin
        )
    }

    private fun deriveOrigin(referrer: String): String? {
        if (referrer.isBlank()) return "https://localhost"
        return runCatching {
            val uri = Uri.parse(referrer)
            val scheme = uri.scheme
            val authority = uri.authority
            if (!scheme.isNullOrBlank() && !authority.isNullOrBlank()) {
                "$scheme://$authority"
            } else {
                "https://localhost"
            }
        }.getOrDefault("https://localhost")
    }

    fun togglePlayPause() {
        if (!_state.value.isInitialized) return
        if (_state.value.errorMessage != null) {
            currentChannel?.let { playChannel(it) }
            return
        }
        safeMpv { mpv ->
            val currentlyPaused = mpv.getPropertyBoolean("pause") ?: false
            mpv.setPropertyBoolean("pause", !currentlyPaused)
        }
    }

    fun toggleMute() {
        if (!_state.value.isInitialized) return
        safeMpv { mpv ->
            val currentlyMuted = mpv.getPropertyBoolean("mute") ?: false
            val nextMute = !currentlyMuted
            mpv.setPropertyBoolean("mute", nextMute)
            _state.update { it.copy(isMuted = nextMute) }
        }
    }

    fun cycleAspectMode() {
        if (!_state.value.isInitialized) return
        val nextMode = when (_state.value.aspectMode) {
            VideoAspectMode.FIT -> VideoAspectMode.ZOOM
            VideoAspectMode.ZOOM -> VideoAspectMode.STRETCH
            VideoAspectMode.STRETCH -> VideoAspectMode.FIT
        }
        safeMpv { mpv ->
            when (nextMode) {
                VideoAspectMode.FIT -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("panscan", "0.0")
                }
                VideoAspectMode.ZOOM -> {
                    mpv.setPropertyString("keepaspect", "yes")
                    mpv.setPropertyString("panscan", "1.0")
                }
                VideoAspectMode.STRETCH -> {
                    mpv.setPropertyString("keepaspect", "no")
                    mpv.setPropertyString("panscan", "0.0")
                }
            }
        }
        _state.update { it.copy(aspectMode = nextMode) }
    }

    fun cycleAudioTrack() {
        if (!_state.value.isInitialized) return
        safeMpv { it.command(arrayOf("cycle", "aid")) }
    }

    fun cycleSubtitleTrack() {
        if (!_state.value.isInitialized) return
        safeMpv { it.command(arrayOf("cycle", "sid")) }
    }

    fun destroy() {
        retryJob?.cancel()
        controllerScope.cancel()
        val mpv = mpvLib ?: return
        mpvLib = null
        surfaceAttached = false
        try {
            mpv.removeObserver(this)
            mpv.setPropertyBoolean("pause", true)
            mpv.command(arrayOf("stop"))
            mpv.setPropertyString("vo", "null")
            mpv.detachSurface()
            mpv.destroy()
        } catch (_: Throwable) {
            // Ignore native teardown races on process exit
        }
        _state.value = PlayerUiState()
    }

    override fun eventProperty(property: String) = Unit

    override fun eventProperty(property: String, value: Long) {
        if (property == "video-params/w" || property == "video-params/h") {
            val w = safeMpv { it.getPropertyInt("video-params/w") } ?: 0
            val h = safeMpv { it.getPropertyInt("video-params/h") } ?: 0
            if (w > 0 && h > 0) {
                playbackStartedForCurrentAttempt = true
                _state.update {
                    it.copy(
                        videoResolution = "${w}x${h}",
                        hasConfirmedPlayback = true,
                        errorMessage = null
                    )
                }
            }
        }
    }

    override fun eventProperty(property: String, value: Boolean) {
        when (property) {
            "pause" -> {
                if (isBackgrounded && !value) {
                    safeMpv { it.setPropertyBoolean("pause", true) }
                    _state.update { it.copy(isPlaying = false) }
                } else {
                    _state.update { it.copy(isPlaying = !value) }
                }
            }
            "paused-for-cache" -> {
                if (!isBackgrounded) {
                    _state.update { it.copy(isBuffering = value) }
                }
            }
            "core-idle" -> {
                if (!value) {
                    _state.update { it.copy(isBuffering = false) }
                }
            }
        }
    }

    override fun eventProperty(property: String, value: String) = Unit
    override fun eventProperty(property: String, value: Double) = Unit

    override fun event(eventId: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_START_FILE -> {
                awaitingStartEvent = false
                if (!isBackgrounded) {
                    _state.update { it.copy(isBuffering = true, errorMessage = null) }
                }
            }
            8, // MPV_EVENT_FILE_LOADED
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                if (isBackgrounded) {
                    safeMpv { it.setPropertyBoolean("pause", true) }
                    _state.update { it.copy(isBuffering = false, isPlaying = false) }
                } else {
                    playbackStartedForCurrentAttempt = true
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = true,
                            hasConfirmedPlayback = true,
                            errorMessage = null
                        )
                    }
                }
            }
            7 -> { // MPV_EVENT_END_FILE
                if (awaitingStartEvent) {
                    return
                }

                val failedBeforeStart = !playbackStartedForCurrentAttempt
                val channelToRetry = currentChannel

                if (failedBeforeStart && retryAttempt == 0 && channelToRetry != null && !isBackgrounded) {
                    retryAttempt = 1
                    // Dispatch retry off the native JNI event thread so libmpv finishes END_FILE cleanly first
                    retryJob?.cancel()
                    retryJob = controllerScope.launch {
                        val mpv = mpvLib ?: return@launch
                        if (!surfaceAttached || isBackgrounded) return@launch
                        val parsed = parseStreamAndPipeHeaders(channelToRetry.streamUrl)
                        loadChannelInternal(mpv, channelToRetry, parsed, useDesktopMpvFallback = true)
                    }
                } else {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            hasConfirmedPlayback = false,
                            errorMessage = if (failedBeforeStart) {
                                "Channel unavailable: stream is offline, missing, or unreachable."
                            } else {
                                it.errorMessage
                            }
                        )
                    }
                }
            }
        }
    }
}
