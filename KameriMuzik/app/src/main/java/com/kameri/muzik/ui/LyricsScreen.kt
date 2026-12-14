package com.kameri.muzik.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kameri.muzik.MainViewModel
import com.kameri.muzik.data.Lyrics
import com.kameri.muzik.data.LyricsRepo
import com.kameri.muzik.ui.theme.KType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Tam ekran şarkı sözleri. Zamanlı sözlerde o anki satır büyür ve altın rengiyle
 * öne çıkar, ekran kendiliğinden kayar; bir satıra dokununca şarkı oraya atlar.
 */
@Composable
fun LyricsScreen(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    val night = PlayerColors
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val track = vm.current
    BackHandler { overlays.close() }

    var lyrics by remember(track?.key) { mutableStateOf(track?.let { LyricsRepo.cached(ctx, it) }) }
    var loading by remember(track?.key) { mutableStateOf(false) }
    var tried by remember(track?.key) { mutableStateOf(false) }

    suspend fun load(force: Boolean) {
        val t = track ?: return
        loading = true
        lyrics = LyricsRepo.get(ctx, t, force)
        loading = false; tried = true
    }
    LaunchedEffect(track?.key) { if (lyrics == null && track != null && track.id >= 0) load(false) }

    // Çalma konumu: sözlerin akması için sık okunur.
    var pos by remember { mutableLongStateOf(0L) }
    LaunchedEffect(Unit) {
        while (true) { pos = vm.player.position; delay(120) }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(Color(0xFF12201B), night.bg, Color(0xFF070908))))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { }
    ) {
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
            // Üst satır: kapat, parça, yenile
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RoundIcon(Icons.Rounded.KeyboardArrowDown, "Kapat") { overlays.close() }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(track?.title ?: "", style = KType.RowTitle, color = night.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track?.artist ?: "", style = KType.Body, color = night.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                val k = com.kameri.muzik.playback.Karaoke
                RoundIcon(Icons.Rounded.Mic, if (k.on) "Karaokeyi kapat" else "Karaoke", active = k.on) {
                    k.change(!k.on)
                    vm.post(if (k.on) "Karaoke açık · vokal kısıldı" else "Karaoke kapalı")
                }
                Spacer(Modifier.width(8.dp))
                RoundIcon(Icons.Rounded.Share, "Söz kartı paylaş") {
                    val t = track; val l = lyrics
                    if (t != null && l != null) {
                        val lines = if (l.synced) {
                            val i = l.lines.indexOfLast { it.timeMs <= pos + 150 }.coerceAtLeast(0)
                            l.lines.drop(i).map { it.text }.filter { it.isNotBlank() }.take(2)
                        } else (l.plain ?: "").lines().filter { it.isNotBlank() }.take(4)
                        scope.launch { LyricCard.share(ctx, t, lines) }
                    }
                }
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                val l = lyrics
                when {
                    track == null -> Unit
                    track.id < 0 -> Message("Bu yayında söz yok", "Radyo ve podcastlerde şarkı sözü gösterilmez.", null) {}
                    loading && l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = night.gold, strokeWidth = 2.5.dp)
                            Spacer(Modifier.height(16.dp))
                            Text("Sözler aranıyor…", style = KType.Subtitle, color = night.textSecondary)
                        }
                    }
                    l == null || l.empty -> Message(
                        if (tried) "Bu parçanın sözü bulunamadı" else "Sözler yükleniyor",
                        if (tried) "Şarkı adı ya da sanatçı dosyada farklı yazılmış olabilir. İnternet bağlantını kontrol edip yeniden arayabilirsin." else "",
                        if (tried) "Yeniden ara" else null,
                    ) { scope.launch { load(true) } }
                    l.instrumental && !l.synced && l.plain.isNullOrBlank() -> Message("Enstrümantal parça", "Bu parçada söz yok.", null) {}
                    l.synced -> SyncedLyrics(
                        l, pos, com.kameri.muzik.playback.Karaoke.on,
                        onShare = { i -> scope.launch { LyricCard.share(ctx, track, l.lines.drop(i).map { it.text }.filter { it.isNotBlank() }.take(2)) } },
                    ) { ms -> vm.player.seekTo(ms) }
                    else -> PlainLyrics(l.plain ?: "")
                }
            }

            // Alt satır: çal / duraklat
            Row(
                Modifier.fillMaxWidth().padding(bottom = 14.dp, top = 6.dp),
                horizontalArrangement = Arrangement.Center,
            ) {
                Box(
                    Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(night.gold)
                        .clickable { vm.player.toggle() },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        if (vm.player.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (vm.player.isPlaying) "Duraklat" else "Çal",
                        tint = night.bg,
                        modifier = Modifier.size(34.dp),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalTextApi::class)
@Composable
private fun SyncedLyrics(l: Lyrics, pos: Long, karaoke: Boolean, onShare: (Int) -> Unit, onSeek: (Long) -> Unit) {
    val night = PlayerColors
    val lines = l.lines
    val cur = remember(lines, pos) {
        var k = -1
        for (i in lines.indices) { if (lines[i].timeMs <= pos + 150) k = i else break }
        k
    }
    val state = rememberLazyListState()
    val h = LocalConfiguration.current.screenHeightDp
    val offsetPx = with(LocalDensity.current) { (h * 0.28f).dp.roundToPx() }
    var userScroll by remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.isScrollInProgress) { if (state.isScrollInProgress) userScroll = System.currentTimeMillis() }
    LaunchedEffect(cur) {
        if (cur >= 0 && System.currentTimeMillis() - userScroll > 3500) {
            state.animateScrollToItem(cur + 1, -offsetPx)
        }
    }
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 26.dp, end = 26.dp, top = (h * 0.3f).dp, bottom = (h * 0.45f).dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        item { Spacer(Modifier.height(1.dp)) }
        itemsIndexed(lines) { i, line ->
            val active = i == cur
            val past = i < cur
            val color by animateColorAsState(
                when { active -> night.gold; past -> night.text.copy(alpha = 0.38f); else -> night.text.copy(alpha = 0.62f) },
                label = "lyricColor",
            )
            val scale by animateFloatAsState(if (active) 1f else 0.9f, label = "lyricScale")
            // Karaokede söylenen satır soldan sağa altınla dolar.
            val fill = if (karaoke && active) {
                val end = lines.getOrNull(i + 1)?.timeMs ?: (line.timeMs + 5000)
                ((pos - line.timeMs).toFloat() / ((end - line.timeMs) * 0.9f).coerceAtLeast(300f)).coerceIn(0f, 1f)
            } else -1f
            Text(
                line.text.ifBlank { "♪" },
                style = if (fill >= 0f) KType.Lyric.copy(
                    brush = Brush.horizontalGradient(
                        0f to night.gold, fill to night.gold, (fill + 0.001f).coerceAtMost(1f) to Color.White, 1f to Color.White,
                    ),
                ) else KType.Lyric,
                color = if (fill >= 0f) Color.Unspecified else color,
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer { scaleX = scale; scaleY = scale; transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0.5f) }
                    .clip(RoundedCornerShape(10.dp))
                    .combinedClickable(onClick = { onSeek(line.timeMs) }, onLongClick = { onShare(i) })
                    .padding(vertical = 4.dp),
            )
        }
        item {
            Text(
                "Sözler: LRCLIB",
                style = KType.Time,
                color = night.textSecondary.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 30.dp),
            )
        }
    }
}

@Composable
private fun PlainLyrics(text: String) {
    val night = PlayerColors
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 26.dp, vertical = 20.dp),
    ) {
        Text(
            "Bu sözler zamanlı değil; şarkıyla birlikte akmaz.",
            style = KType.Body,
            color = night.textSecondary,
        )
        Spacer(Modifier.height(18.dp))
        Text(text, style = KType.Lyric.copy(fontSize = KType.Lyric.fontSize * 0.82f, lineHeight = KType.Lyric.lineHeight * 0.88f), color = night.text)
        Spacer(Modifier.height(60.dp))
    }
}

@Composable
private fun Message(title: String, body: String, action: String?, onAction: () -> Unit) {
    val night = PlayerColors
    Column(
        Modifier.fillMaxSize().padding(36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(title, style = KType.Title, color = night.text, textAlign = TextAlign.Center)
        if (body.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Text(body, style = KType.Subtitle, color = night.textSecondary, textAlign = TextAlign.Center)
        }
        if (action != null) {
            Spacer(Modifier.height(24.dp))
            Text(
                action,
                style = KType.Label,
                color = night.bg,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(night.gold)
                    .clickable(onClick = onAction)
                    .padding(horizontal = 26.dp, vertical = 14.dp),
            )
        }
    }
}

@Composable
private fun RoundIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val night = PlayerColors
    Box(
        Modifier
            .size(46.dp)
            .clip(CircleShape)
            .background(if (active) night.gold else night.text.copy(alpha = 0.08f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = label, tint = if (active) night.bg else night.text, modifier = Modifier.size(26.dp))
    }
}
