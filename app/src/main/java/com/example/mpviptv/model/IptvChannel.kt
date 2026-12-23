package com.example.mpviptv.model

data class IptvChannel(
    val id: String,
    val name: String,
    val streamUrl: String,
    val group: String = "Uncategorized",
    val logoUrl: String? = null,
    val tvgId: String? = null,
    val userAgent: String? = null,
    val referrer: String? = null
)
