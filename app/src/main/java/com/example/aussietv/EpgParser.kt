package com.example.aussietv

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.GZIPInputStream

data class EpgProgram(
    val channelId: String,
    val title: String,
    val description: String,
    val startMillis: Long,
    val stopMillis: Long
)

// Returns a Map keyed by channel tvg-id -> sorted list of programs
suspend fun fetchEpgData(epgUrl: String): Map<String, List<EpgProgram>> = withContext(Dispatchers.IO) {
    val connection = (URL(epgUrl).openConnection() as HttpURLConnection).apply {
        setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
        connectTimeout = 15000
        readTimeout = 20000
    }

    val rawStream = connection.inputStream
    val xmlStream = if (epgUrl.endsWith(".gz")) GZIPInputStream(rawStream) else rawStream

    val factory = XmlPullParserFactory.newInstance()
    val parser = factory.newPullParser()
    parser.setInput(xmlStream, "UTF-8")

    // XMLTV format: "20261204200000 +1100" or "20261204090000 +0000"
    val dateFormatWithTz = SimpleDateFormat("yyyyMMddHHmmss Z", Locale.US)
    val dateFormatNoTz = SimpleDateFormat("yyyyMMddHHmmss", Locale.US)

    fun parseXmltvTime(raw: String?): Long {
        if (raw.isNullOrBlank()) return 0L
        return runCatching {
            if (raw.contains(" ")) dateFormatWithTz.parse(raw)?.time ?: 0L
            else dateFormatNoTz.parse(raw)?.time ?: 0L
        }.getOrDefault(0L)
    }

    // Only keep programs from 2 hours ago up to 36 hours ahead to keep RAM fast & light
    val now = System.currentTimeMillis()
    val minTime = now - (2 * 60 * 60 * 1000L)
    val maxTime = now + (36 * 60 * 60 * 1000L)

    val programMap = mutableMapOf<String, MutableList<EpgProgram>>()
    var currentChannelId = ""
    var currentStart = 0L
    var currentStop = 0L
    var currentTitle = ""
    var currentDesc = ""
    var insideProgramme = false

    var eventType = parser.eventType
    while (eventType != XmlPullParser.END_DOCUMENT) {
        when (eventType) {
            XmlPullParser.START_TAG -> {
                when (parser.name) {
                    "programme" -> {
                        currentChannelId = parser.getAttributeValue(null, "channel") ?: ""
                        currentStart = parseXmltvTime(parser.getAttributeValue(null, "start"))
                        currentStop = parseXmltvTime(parser.getAttributeValue(null, "stop"))
                        currentTitle = ""
                        currentDesc = ""
                        insideProgramme = currentStop > minTime && currentStart < maxTime
                    }
                    "title" -> if (insideProgramme) currentTitle = parser.nextText().trim()
                    "desc" -> if (insideProgramme) currentDesc = parser.nextText().trim()
                }
            }
            XmlPullParser.END_TAG -> {
                if (parser.name == "programme" && insideProgramme && currentChannelId.isNotEmpty()) {
                    val list = programMap.getOrPut(currentChannelId) { mutableListOf() }
                    list.add(
                        EpgProgram(
                            channelId = currentChannelId,
                            title = currentTitle.ifEmpty { "No Title" },
                            description = currentDesc,
                            startMillis = currentStart,
                            stopMillis = currentStop
                        )
                    )
                    insideProgramme = false
                }
            }
        }
        eventType = parser.next()
    }

    xmlStream.close()
    // Ensure each channel's schedule is sorted chronologically
    programMap.mapValues { (_, list) -> list.sortedBy { it.startMillis } }
}

// Helper to find Now & Next programs for a channel at the current moment
fun getNowAndNext(programs: List<EpgProgram>?, nowMillis: Long = System.currentTimeMillis()): Pair<EpgProgram?, EpgProgram?> {
    if (programs.isNullOrEmpty()) return null to null
    val currentIndex = programs.indexOfFirst { nowMillis in it.startMillis until it.stopMillis }
    if (currentIndex == -1) {
        val upcoming = programs.firstOrNull { it.startMillis > nowMillis }
        return null to upcoming
    }
    val nowProg = programs[currentIndex]
    val nextProg = programs.getOrNull(currentIndex + 1)
    return nowProg to nextProg
}