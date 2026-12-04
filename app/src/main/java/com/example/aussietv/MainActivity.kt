@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.example.aussietv

import androidx.tv.material3.ExperimentalTvMaterial3Api

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.*
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextOverflow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent { AussieTvApp() }
    }
}

@Composable
fun AussieTvApp() {
    var channels by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var epgMap by remember { mutableStateOf<Map<String, List<EpgProgram>>>(emptyMap()) }
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }

    var currentIndex by remember { mutableIntStateOf(0) }
    var isMenuOpen by remember { mutableStateOf(false) }
    var bannerText by remember { mutableStateOf<String?>("Fetching Sydney M3U playlist...") }

    val playerFocusRequester = remember { FocusRequester() }
    val listFocusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    LaunchedEffect(Unit) {
        try {
            val epgUrl = "https://" + "i.mjh.nz/au/Sydney/epg.xml.gz"
            val parsed = fetchEpgData(epgUrl)
            epgMap = parsed
            bannerText = "Guide loaded for ${parsed.size} channels"
        } catch (e: Exception) {
            bannerText = "EPG Error: ${e.message}"
        }
    }

    LaunchedEffect(Unit) {
        try {
            val playlistUrl = "https://" + "i.mjh.nz/au/Sydney/raw-tv.m3u8"
            val fetched = fetchM3uChannels(playlistUrl)
            if (fetched.isNotEmpty()) {
                channels = fetched
                bannerText = "${fetched[0].number}  ${fetched[0].name}"
            } else {
                bannerText = "Playlist downloaded, but 0 channels found."
            }
        } catch (e: Exception) {
            bannerText = "Playlist Error: ${e.message}"
        }
    }

    LaunchedEffect(bannerText) {
        if (bannerText != null && channels.isNotEmpty()) {
            delay(4000)
            bannerText = null
        }
    }

    LaunchedEffect(isMenuOpen, channels) {
        if (channels.isNotEmpty()) {
            if (isMenuOpen) {
                listState.scrollToItem(currentIndex)
                runCatching { listFocusRequester.requestFocus() }
            } else {
                runCatching { playerFocusRequester.requestFocus() }
            }
        }
    }

    BackHandler(enabled = isMenuOpen) { isMenuOpen = false }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (channels.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .focusRequester(playerFocusRequester)
                    .focusable()
                    .onKeyEvent { event ->
                        if (event.type == KeyEventType.KeyUp && !isMenuOpen) {
                            when (event.key) {
                                Key.DirectionCenter, Key.Enter, Key.DirectionLeft, Key.DirectionRight -> {
                                    isMenuOpen = true
                                    true
                                }
                                Key.ChannelUp -> {
                                    currentIndex = (currentIndex - 1 + channels.size) % channels.size
                                    bannerText = "${channels[currentIndex].number}  ${channels[currentIndex].name}"
                                    true
                                }
                                Key.ChannelDown -> {
                                    currentIndex = (currentIndex + 1) % channels.size
                                    bannerText = "${channels[currentIndex].number}  ${channels[currentIndex].name}"
                                    true
                                }
                                else -> false
                            }
                        } else false
                    }
            ) {
                VideoPlayer(channel = channels[currentIndex], onError = { bannerText = it })
            }

            if (isMenuOpen)
            {
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(380.dp)
                        .background(Color(0xE612151C))
                        .padding(16.dp)
                ) {
                    Text(
                        text = "Sydney TV (${channels.size} ch • ${epgMap.size} EPG)",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(bottom = 12.dp, start = 8.dp)
                    )
                    LazyColumn(
                        state = listState,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        itemsIndexed(
                            items = channels,
                            key = { index, channel -> "${index}_${channel.url}" }
                        ) { index, channel ->
                            val isSelected = index == currentIndex
                            Surface(
                                onClick = {
                                    currentIndex = index
                                    isMenuOpen = false
                                    bannerText = "${channel.number}  ${channel.name}"
                                },
                                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                                colors = ClickableSurfaceDefaults.colors(
                                    containerColor = if (isSelected) Color(0xFF1E3A5F) else Color(0xFF1E222D),
                                    focusedContainerColor = Color(0xFF2B5B9E),
                                    contentColor = Color.White,
                                    focusedContentColor = Color.White
                                ),
                                border = ClickableSurfaceDefaults.border(
                                    focusedBorder = Border(BorderStroke(2.dp, Color(0xFF64B5F6)))
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .then(if (isSelected) Modifier.focusRequester(listFocusRequester) else Modifier)
                            ) {
                                val (nowProg, _) = remember(epgMap, channel.tvgId) {
                                    getNowAndNext(epgMap[channel.tvgId])
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = channel.number.ifEmpty { "•" },
                                        color = Color(0xFF90CAF9),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        modifier = Modifier.width(42.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = channel.name,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (nowProg != null) {
                                            Text(
                                                text = "${timeFormat.format(Date(nowProg.startMillis))} • ${nowProg.title}",
                                                color = Color(0xFFB0BEC5),
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = bannerText != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomStart)
        ) {
            val activeChannel = channels.getOrNull(currentIndex)
            val (nowProg, nextProg) = remember(epgMap, activeChannel?.tvgId, bannerText) {
                getNowAndNext(epgMap[activeChannel?.tvgId])
            }

            Column(
                modifier = Modifier
                    .padding(24.dp)
                    .background(Color(0xDD10131A), RoundedCornerShape(10.dp))
                    .padding(horizontal = 22.dp, vertical = 14.dp)
            ) {
                Text(
                    text = bannerText ?: "",
                    color = Color(0xFF64B5F6),
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold
                )
                if (nowProg != null) {
                    Text(
                        text = "NOW (${timeFormat.format(Date(nowProg.startMillis))}): ${nowProg.title}",
                        color = Color.White,
                        fontSize = 17.sp,
                        modifier = Modifier.padding(top = 4.dp)
                    )
                }
                if (nextProg != null) {
                    Text(
                        text = "NEXT (${timeFormat.format(Date(nextProg.startMillis))}): ${nextProg.title}",
                        color = Color(0xFFB0BEC5),
                        fontSize = 15.sp,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

    }
}