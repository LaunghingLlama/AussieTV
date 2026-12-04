package com.example.aussietv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class Channel(
    val number: String,
    val name: String,
    val tvgId: String,
    val logoUrl: String,
    val url: String,
    val userAgent: String = "otg/1.5.1 (AppleTv Apple TV 4; tvOS16.0; appletv.client) libcurl/7.58.0 OpenSSL/1.0.2o zlib/1.2.11 clib/1.8.56",
    val referrer: String = ""
)

suspend fun fetchM3uChannels(m3uUrl: String): List<Channel> = withContext(Dispatchers.IO) {
    val connection = (URL(m3uUrl).openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        connectTimeout = 10000
        readTimeout = 10000
    }
    val lines = connection.inputStream.bufferedReader().readLines()
    val list = mutableListOf<Channel>()

    var currentName = "Unknown Channel"
    var currentNumber = ""
    var currentTvgId = ""
    var currentLogo = ""
    var currentUserAgent = "otg/1.5.1 (AppleTv Apple TV 4; tvOS16.0; appletv.client) libcurl/7.58.0 OpenSSL/1.0.2o zlib/1.2.11 clib/1.8.56"
    var currentReferrer = ""

    for (line in lines) {
        val trimmed = line.trim()
        when {
            trimmed.startsWith("#EXTINF:") -> {
                currentName = trimmed.substringAfterLast(",").trim()
                currentNumber = extractTag(trimmed, "tvg-chno")
                currentTvgId = extractTag(trimmed, "tvg-id")
                currentLogo = extractTag(trimmed, "tvg-logo")
            }
            trimmed.startsWith("#EXTVLCOPT:http-user-agent=") -> {
                currentUserAgent = trimmed.substringAfter("http-user-agent=").trim()
            }
            trimmed.startsWith("#EXTVLCOPT:http-referrer=") -> {
                currentReferrer = trimmed.substringAfter("http-referrer=").trim()
            }
            trimmed.startsWith("http") -> {
                list.add(
                    Channel(
                        number = currentNumber,
                        name = currentName,
                        tvgId = currentTvgId,
                        logoUrl = currentLogo,
                        url = trimmed,
                        userAgent = currentUserAgent,
                        referrer = currentReferrer
                    )
                )
                currentReferrer = ""
            }
        }
    }
    list
}

private fun extractTag(line: String, tagName: String): String {
    val key = "$tagName=\""
    if (!line.contains(key)) return ""
    return line.substringAfter(key).substringBefore("\"")
}