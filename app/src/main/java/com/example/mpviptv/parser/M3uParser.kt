package com.example.mpviptv.parser

import com.example.mpviptv.model.IptvChannel
import java.util.UUID

object M3uParser {

    private val tvgIdRegex = Regex("""tvg-id="([^"]*)"""")
    private val tvgLogoRegex = Regex("""tvg-logo="([^"]*)"""")
    private val groupTitleRegex = Regex("""group-title="([^"]*)"""")

    fun parse(content: String, sourceUrl: String? = null, fallbackName: String = "Custom Stream"): List<IptvChannel> {
        val lines = content
            .removePrefix("\uFEFF")
            .lines()
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        val canPlaySourceDirectly = !sourceUrl.isNullOrBlank() &&
            !sourceUrl.startsWith("content://", ignoreCase = true)

        if (lines.isEmpty()) {
            return if (canPlaySourceDirectly) {
                listOf(
                    IptvChannel(
                        id = UUID.randomUUID().toString(),
                        name = fallbackName,
                        streamUrl = sourceUrl!!,
                        group = "Direct Stream"
                    )
                )
            } else {
                emptyList()
            }
        }

        val isDirectHlsMedia = lines.any {
            it.startsWith("#EXT-X-TARGETDURATION") ||
                it.startsWith("#EXT-X-MEDIA-SEQUENCE") ||
                it.startsWith("#EXT-X-STREAM-INF")
        }
        if (isDirectHlsMedia && canPlaySourceDirectly) {
            return listOf(
                IptvChannel(
                    id = UUID.randomUUID().toString(),
                    name = fallbackName,
                    streamUrl = sourceUrl!!,
                    group = "Direct M3U8"
                )
            )
        }

        val channels = mutableListOf<IptvChannel>()
        var pendingName: String? = null
        var pendingGroup = "Uncategorized"
        var pendingLogo: String? = null
        var pendingTvgId: String? = null
        var pendingUserAgent: String? = null
        var pendingReferrer: String? = null

        for (line in lines) {
            when {
                line.startsWith("#EXTINF:") -> {
                    val infoPart = line.substringAfter("#EXTINF:")
                    val commaIndex = infoPart.indexOf(',')
                    val metadata = if (commaIndex != -1) infoPart.substring(0, commaIndex) else infoPart
                    pendingName = if (commaIndex != -1) {
                        infoPart.substring(commaIndex + 1).trim().ifEmpty { "Channel ${channels.size + 1}" }
                    } else {
                        "Channel ${channels.size + 1}"
                    }

                    pendingTvgId = tvgIdRegex.find(metadata)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
                    pendingLogo = tvgLogoRegex.find(metadata)?.groupValues?.get(1)?.takeIf { it.isNotBlank() }
                    pendingGroup = groupTitleRegex.find(metadata)?.groupValues?.get(1)
                        ?.takeIf { it.isNotBlank() } ?: "Uncategorized"
                }

                line.startsWith("#EXTVLCOPT:http-user-agent=") -> {
                    pendingUserAgent = line.substringAfter("http-user-agent=").trim()
                }

                line.startsWith("#EXTVLCOPT:http-referrer=") -> {
                    pendingReferrer = line.substringAfter("http-referrer=").trim()
                }

                !line.startsWith("#") -> {
                    val parts = line.split("|", limit = 2)
                    val cleanUrl = parts[0].trim()
                    val pipeHeaders = parts.getOrNull(1)
                    if (pipeHeaders != null) {
                        pipeHeaders.split("&").forEach { param ->
                            val kv = param.split("=", limit = 2)
                            if (kv.size == 2) {
                                when (kv[0].lowercase()) {
                                    "user-agent" -> pendingUserAgent = kv[1]
                                    "referer", "referrer" -> pendingReferrer = kv[1]
                                }
                            }
                        }
                    }

                    if (cleanUrl.startsWith("http://", ignoreCase = true) ||
                        cleanUrl.startsWith("https://", ignoreCase = true) ||
                        cleanUrl.startsWith("rtmp://", ignoreCase = true) ||
                        cleanUrl.startsWith("rtsp://", ignoreCase = true) ||
                        cleanUrl.startsWith("udp://", ignoreCase = true) ||
                        cleanUrl.startsWith("file://", ignoreCase = true)
                    ) {
                        channels.add(
                            IptvChannel(
                                id = UUID.randomUUID().toString(),
                                name = pendingName ?: "Stream ${channels.size + 1}",
                                streamUrl = cleanUrl,
                                group = pendingGroup,
                                logoUrl = pendingLogo,
                                tvgId = pendingTvgId,
                                userAgent = pendingUserAgent,
                                referrer = pendingReferrer
                            )
                        )
                    }

                    pendingName = null
                    pendingGroup = "Uncategorized"
                    pendingLogo = null
                    pendingTvgId = null
                    pendingUserAgent = null
                    pendingReferrer = null
                }
            }
        }

        if (channels.isEmpty() && canPlaySourceDirectly) {
            channels.add(
                IptvChannel(
                    id = UUID.randomUUID().toString(),
                    name = fallbackName,
                    streamUrl = sourceUrl!!,
                    group = "Direct Stream"
                )
            )
        }

        return channels
    }
}
