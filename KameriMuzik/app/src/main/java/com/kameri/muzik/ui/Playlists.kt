package com.kameri.muzik.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.HourglassBottom
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kameri.muzik.MainViewModel
import com.kameri.muzik.data.Track
import com.kameri.muzik.ui.theme.KType
import com.kameri.muzik.ui.theme.LocalKameriColors
import com.kameri.muzik.ui.theme.Motion
import java.util.Locale

private val Turkish = Locale("tr")

/** "1 sa 12 dk" ya da "38 dk" biçiminde toplam süre. */
fun formatTotal(ms: Long): String {
    val minutes = (ms / 60_000L).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h > 0 && m > 0 -> "$h sa $m dk"
        h > 0 -> "$h sa"
        else -> "${m.coerceAtLeast(if (ms > 0) 1 else 0)} dk"
    }
}

/** Listenin ilk dört kapağından oluşan mozaik; az parça varsa tek kapak ya da yıldız. */
@Composable
fun PlaylistCover(
    tracks: List<Track>,
    modifier: Modifier = Modifier,
    corner: Dp = 16.dp,
    icon: ImageVector? = null,
) {
    val c = LocalKameriColors.current
    // Aynı albümden gelen kapaklar tekrar etmesin.
    val arts = remember(tracks) { tracks.distinctBy { it.artworkUri }.take(4) }
    Box(
        modifier
            .clip(RoundedCornerShape(corner))
            .background(
                Brush.linearGradient(listOf(c.muted, c.subtle))
            ),
        contentAlignment = Alignment.Center,
    ) {
        when {
            icon != null -> Icon(icon, contentDescription = null, tint = c.gold, modifier = Modifier.fillMaxSize(0.38f))
            arts.size >= 4 -> Column(Modifier.fillMaxSize()) {
                for (row in 0..1) {
                    Row(Modifier.weight(1f)) {
                        for (col in 0..1) {
                            Artwork(arts[row * 2 + col], Modifier.weight(1f).fillMaxSize(), corner = 0.dp)
                        }
                    }
                }
            }
            arts.isNotEmpty() -> Artwork(arts.first(), Modifier.fillMaxSize(), corner = 0.dp)
            else -> Rosette(color = c.gold.copy(alpha = 0.6f), modifier = Modifier.fillMaxSize(0.42f))
        }
    }
}

// Listeler sekmesi

@Composable
fun PlaylistsTab(vm: MainViewModel, bottomSpace: Dp, query: String) {
    val c = LocalKameriColors.current
    val overlays = LocalOverlays.current
    val q = query.trim().lowercase(Turkish)
    val lists = vm.playlists.filter { q.isEmpty() || it.name.lowercase(Turkish).contains(q) }
    val recent = remember(vm.tracks) { vm.recentlyAdded() }
    val most = remember(vm.tracks, vm.playCounts) { vm.mostPlayed() }
    val favs = remember(vm.tracks, vm.favorites) { vm.tracks.filter { it.key in vm.favorites } }

    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomSpace),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        if (q.isEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text("AKILLI LİSTELER", style = KType.Caps, color = c.textSecondary)
            }
            item(span = { GridItemSpan(2) }) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmartChip(Icons.Rounded.History, "Son eklenenler", recent.size, Modifier.weight(1f)) {
                        overlays.openList = ListRef.Recent
                    }
                    SmartChip(Icons.AutoMirrored.Rounded.TrendingUp, "En çok", most.size, Modifier.weight(1f)) {
                        overlays.openList = ListRef.MostPlayed
                    }
                    SmartChip(Icons.Rounded.Favorite, "Beğeniler", favs.size, Modifier.weight(1f)) {
                        overlays.openList = ListRef.Favorites
                    }
                }
            }
            item(span = { GridItemSpan(2) }) {
                val fresh = remember(vm.tracks) { vm.freshDownloads().size }
                val favLow = remember(vm.tracks, vm.favorites, vm.playCounts) { vm.favoritesRarelyPlayed().size }
                val forgot = remember(vm.tracks, vm.lastPlayed) { vm.forgotten().size }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SmartChip(Icons.Rounded.NewReleases, "Yeni inenler", fresh, Modifier.weight(1f)) {
                        overlays.openList = ListRef.Fresh
                    }
                    SmartChip(Icons.Rounded.FavoriteBorder, "Az dinlenen", favLow, Modifier.weight(1f)) {
                        overlays.openList = ListRef.FavLow
                    }
                    SmartChip(Icons.Rounded.HourglassBottom, "Unutulanlar", forgot, Modifier.weight(1f)) {
                        overlays.openList = ListRef.Forgotten
                    }
                }
            }
            item(span = { GridItemSpan(2) }) {
                Text("LİSTELERİM", style = KType.Caps, color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
            }
            item(key = "new") {
                NewPlaylistCard { overlays.show(Sheet.NewPlaylist()) }
            }
        }
        items(lists, key = { it.id }) { list ->
            val listTracks = remember(list, vm.byKey) { vm.tracksOf(list) }
            PlaylistCard(
                title = list.name,
                subtitle = "${list.keys.size} parça",
                tracks = listTracks,
                playing = vm.player.isPlaying && vm.player.currentKey in list.keys,
                onClick = { overlays.openList = ListRef.User(list.id) },
                onPlay = { vm.play(listTracks, 0) },
                modifier = Modifier.animateItem(),
            )
        }
        if (lists.isEmpty() && q.isNotEmpty()) {
            item(span = { GridItemSpan(2) }) {
                Text(
                    "Aramayla eşleşen liste yok",
                    style = KType.Subtitle,
                    color = c.textSecondary,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 40.dp),
                )
            }
        }
    }
}

@Composable
private fun SmartChip(icon: ImageVector, label: String, count: Int, modifier: Modifier, onClick: () -> Unit) {
    val c = LocalKameriColors.current
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(c.subtle)
            .border(1.dp, c.border, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = c.gold, modifier = Modifier.size(20.dp))
        Spacer(Modifier.height(10.dp))
        Text(label, style = KType.Label, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("$count", style = KType.Time, color = c.textSecondary)
    }
}

@Composable
private fun NewPlaylistCard(onClick: () -> Unit) {
    val c = LocalKameriColors.current
    Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(16.dp))
                .border(1.5.dp, c.gold.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .background(c.gold.copy(alpha = 0.06f)),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(c.gold),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, tint = c.bg, modifier = Modifier.size(28.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("Yeni liste", style = KType.RowTitle, color = c.gold, modifier = Modifier.padding(horizontal = 2.dp))
        Text("Sevdiklerini topla", style = KType.Body, color = c.textSecondary, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

@Composable
private fun PlaylistCard(
    title: String,
    subtitle: String,
    tracks: List<Track>,
    playing: Boolean,
    onClick: () -> Unit,
    onPlay: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = LocalKameriColors.current
    val haptic = LocalHapticFeedback.current
    Column(modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick)) {
        Box {
            PlaylistCover(tracks, Modifier.fillMaxWidth().aspectRatio(1f))
            if (tracks.isNotEmpty()) {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(c.gold)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onPlay()
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    if (playing) {
                        Rosette(color = c.bg, modifier = Modifier.size(20.dp), stroke = 1.8.dp, spinning = true)
                    } else {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Çal", tint = c.bg, modifier = Modifier.size(24.dp))
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = KType.RowTitle,
            color = c.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 2.dp),
        )
        Text(subtitle, style = KType.Body, color = c.textSecondary, modifier = Modifier.padding(horizontal = 2.dp))
    }
}

// Liste ayrıntısı

@Composable
fun PlaylistScreen(vm: MainViewModel, ref: ListRef, onPlay: (List<Track>, Int) -> Unit) {
    val c = LocalKameriColors.current
    val overlays = LocalOverlays.current
    val haptic = LocalHapticFeedback.current
    var picking by rememberSaveable { mutableStateOf(false) }

    val user = (ref as? ListRef.User)?.let { vm.playlist(it.id) }
    if (ref is ListRef.User && user == null) {
        // Liste silindi: ekranı kapat.
        LaunchedEffect(ref) { overlays.openList = null }
        return
    }
    val title = when (ref) {
        is ListRef.User -> user!!.name
        ListRef.Recent -> "Son eklenenler"
        ListRef.MostPlayed -> "En çok dinlenenler"
        ListRef.Favorites -> "Beğeniler"
        ListRef.Fresh -> "Yeni inenler"
        ListRef.FavLow -> "Beğenip az dinlediklerin"
        ListRef.Forgotten -> "Uzun zamandır dinlemediklerin"
    }
    val tracks = when (ref) {
        is ListRef.User -> remember(user, vm.byKey) { vm.tracksOf(user!!) }
        ListRef.Recent -> remember(vm.tracks) { vm.recentlyAdded() }
        ListRef.MostPlayed -> remember(vm.tracks, vm.playCounts) { vm.mostPlayed() }
        ListRef.Favorites -> remember(vm.tracks, vm.favorites) { vm.tracks.filter { it.key in vm.favorites } }
        ListRef.Fresh -> remember(vm.tracks) { vm.freshDownloads() }
        ListRef.FavLow -> remember(vm.tracks, vm.favorites, vm.playCounts) { vm.favoritesRarelyPlayed() }
        ListRef.Forgotten -> remember(vm.tracks, vm.lastPlayed) { vm.forgotten() }
    }
    val icon = when (ref) {
        ListRef.Recent -> Icons.Rounded.History
        ListRef.MostPlayed -> Icons.AutoMirrored.Rounded.TrendingUp
        ListRef.Favorites -> Icons.Rounded.Favorite
        else -> null
    }
    val ambient = rememberAmbientColor(tracks.firstOrNull())
    val listState = rememberLazyListState()
    val collapsed by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 420 } }
    val barAlpha by animateFloatAsState(if (collapsed) 1f else 0f, Motion.enter(), label = "barAlpha")

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val bottomSpace = navBottom + (if (vm.current != null) 96.dp else 24.dp)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    BackHandler(enabled = !picking) { overlays.openList = null }

    Box(
        Modifier
            .fillMaxSize()
            .background(c.bg)
    ) {
        // Kapaktan gelen yumuşak ışık
        Box(
            Modifier
                .fillMaxWidth()
                .height(420.dp)
                .background(Brush.verticalGradient(listOf(ambient.copy(alpha = if (c.isDark) 0.9f else 0.35f), c.bg)))
        )

        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(top = statusTop + 56.dp, bottom = bottomSpace),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = "header") {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PlaylistCover(
                        tracks,
                        Modifier
                            .size(200.dp)
                            .graphicsLayer {
                                val f = (listState.firstVisibleItemScrollOffset / 600f).coerceIn(0f, 1f)
                                alpha = 1f - f
                                scaleX = 1f - f * 0.15f
                                scaleY = 1f - f * 0.15f
                            },
                        corner = 22.dp,
                        icon = icon,
                    )
                    Spacer(Modifier.height(20.dp))
                    Text(title, style = KType.Display, color = c.text, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (tracks.isEmpty()) "Boş liste" else "${tracks.size} parça · ${formatTotal(tracks.sumOf { it.durationMs })}",
                        style = KType.Subtitle,
                        color = c.textSecondary,
                    )
                    Spacer(Modifier.height(20.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        ActionPill(Icons.Rounded.PlayArrow, "Çal", filled = true, enabled = tracks.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.player.controller?.shuffleModeEnabled = false
                            onPlay(tracks, 0)
                        }
                        ActionPill(Icons.Rounded.Shuffle, "Karıştır", filled = false, enabled = tracks.isNotEmpty()) {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            vm.shufflePlay(tracks)
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (user != null) {
                            RoundIcon(Icons.Rounded.Add, "Parça ekle") { picking = true }
                        }
                        if (tracks.isNotEmpty()) {
                            RoundIcon(Icons.AutoMirrored.Rounded.PlaylistAdd, "Sıraya ekle") { vm.enqueue(tracks) }
                        }
                        if (user != null) {
                            RoundIcon(Icons.Rounded.Edit, "Yeniden adlandır") { overlays.show(Sheet.Rename(user.id)) }
                            RoundIcon(Icons.Rounded.DeleteOutline, "Listeyi sil") { overlays.show(Sheet.ConfirmDelete(user.id)) }
                        } else if (tracks.isNotEmpty()) {
                            RoundIcon(Icons.Rounded.Add, "Liste olarak kaydet") { overlays.show(Sheet.NewPlaylist(tracks)) }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }

            if (tracks.isEmpty()) {
                item(key = "empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            when (ref) {
                                is ListRef.User -> "Bu liste henüz boş. Parça ekleyerek başla."
                                ListRef.MostPlayed -> "Dinledikçe en sevdiğin parçalar burada belirir."
                                ListRef.Favorites -> "Beğendiğin parçalar burada toplanır."
                                ListRef.Recent -> "Cihazda müzik bulunamadı."
                                ListRef.Fresh -> "Son 7 günde yeni parça eklenmemiş."
                                ListRef.FavLow -> "Beğendiğin her parçayı sık dinliyorsun."
                                ListRef.Forgotten -> "Bir ay önce dinleyip sonra unuttuğun parçalar burada belirir."
                            },
                            style = KType.Subtitle,
                            color = c.textSecondary,
                            textAlign = TextAlign.Center,
                        )
                        if (user != null) {
                            Spacer(Modifier.height(18.dp))
                            ActionPill(Icons.Rounded.Add, "Parça ekle", filled = true, enabled = true) { picking = true }
                        }
                    }
                }
            }

            itemsIndexed(tracks, key = { i, t -> "${t.key}-$i" }) { index, track ->
                TrackRow(
                    track = track,
                    isCurrent = vm.player.currentKey == track.key,
                    isPlaying = vm.player.isPlaying,
                    isFavorite = track.key in vm.favorites,
                    onClick = { onPlay(tracks, index) },
                    onFavorite = { vm.toggleFavorite(track) },
                    onMore = { overlays.show(Sheet.TrackActions(track, user?.id, if (user != null) index else -1)) },
                    leading = if (ref == ListRef.MostPlayed) "${index + 1}" else null,
                    modifier = Modifier.animateItem(),
                )
            }
        }

        // Üst çubuk: kaydırınca başlık belirir
        Row(
            Modifier
                .fillMaxWidth()
                .background(c.bg.copy(alpha = barAlpha))
                .statusBarsPadding()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { overlays.openList = null }) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Geri", tint = c.text)
            }
            Text(
                title,
                style = KType.RowTitle,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .graphicsLayer { alpha = barAlpha },
            )
            Spacer(Modifier.width(48.dp))
        }

        AnimatedVisibility(
            visible = picking && user != null,
            enter = fadeIn(Motion.enter()) + slideInVertically(Motion.enter()) { it / 6 },
            exit = fadeOut(Motion.exit()) + slideOutVertically(Motion.exit()) { it / 6 },
        ) {
            if (user != null) {
                TrackPicker(
                    vm = vm,
                    title = "“${user.name}” listesine ekle",
                    already = user.keys.toSet(),
                    onDismiss = { picking = false },
                    onConfirm = { chosen ->
                        vm.addToPlaylist(user.id, chosen)
                        picking = false
                    },
                )
            }
        }
    }
}

@Composable
private fun ActionPill(icon: ImageVector, label: String, filled: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (filled) c.gold else Color.Transparent)
            .border(1.dp, if (filled) c.gold else c.border, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .padding(horizontal = 22.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (filled) c.bg else c.text, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = KType.Label, color = if (filled) c.bg else c.text)
    }
}

@Composable
private fun RoundIcon(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = LocalKameriColors.current
    IconButton(onClick = onClick) {
        Icon(icon, contentDescription = label, tint = c.textSecondary)
    }
}

// Çoklu seçimle parça ekleme

@Composable
private fun TrackPicker(
    vm: MainViewModel,
    title: String,
    already: Set<String>,
    onDismiss: () -> Unit,
    onConfirm: (List<Track>) -> Unit,
) {
    val c = LocalKameriColors.current
    val haptic = LocalHapticFeedback.current
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf(emptySet<String>()) }
    val all = remember(vm.tracks) { vm.tracks.filter { !it.isVideo } }
    val shown = remember(all, query) {
        val q = query.trim().lowercase(Turkish)
        if (q.isEmpty()) all
        else all.filter {
            it.title.lowercase(Turkish).contains(q) ||
                it.artist.lowercase(Turkish).contains(q) ||
                it.album.lowercase(Turkish).contains(q)
        }
    }

    BackHandler(onBack = onDismiss)

    Column(
        Modifier
            .fillMaxSize()
            .background(c.bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.Rounded.Close, contentDescription = "Kapat", tint = c.text)
            }
            Text(title, style = KType.RowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val allChosen = shown.isNotEmpty() && shown.all { it.key in selected || it.key in already }
            Text(
                if (allChosen) "Hiçbiri" else "Tümü",
                style = KType.Label,
                color = c.gold,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        selected = if (allChosen) selected - shown.map { it.key }.toSet()
                        else selected + shown.map { it.key }.filter { it !in already }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        Row(
            Modifier
                .padding(horizontal = 20.dp, vertical = 6.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(c.subtle)
                .border(1.dp, c.border, RoundedCornerShape(16.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Search, contentDescription = null, tint = c.textSecondary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle = KType.Subtitle.copy(color = c.text),
                cursorBrush = SolidColor(c.gold),
                modifier = Modifier.weight(1f),
                decorationBox = { inner ->
                    Box {
                        if (query.isEmpty()) Text("Parça, sanatçı ya da albüm", style = KType.Subtitle, color = c.textSecondary)
                        inner()
                    }
                },
            )
        }

        LazyColumn(Modifier.weight(1f)) {
            itemsIndexed(shown, key = { _, t -> t.key }) { _, track ->
                val inList = track.key in already
                val checked = inList || track.key in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable(enabled = !inList) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            selected = if (track.key in selected) selected - track.key else selected + track.key
                        }
                        .graphicsLayer { alpha = if (inList) 0.5f else 1f }
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(track, Modifier.size(46.dp))
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = KType.RowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (inList) "Zaten listede" else track.artist,
                            style = KType.Body,
                            color = c.textSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Box(
                        Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(if (checked) c.gold else Color.Transparent)
                            .border(1.5.dp, if (checked) c.gold else c.border, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (checked) Icon(Icons.Rounded.Check, contentDescription = null, tint = c.bg, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }

        val count = selected.size
        Box(
            Modifier
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .fillMaxWidth()
                .height(52.dp)
                .clip(CircleShape)
                .background(if (count > 0) c.gold else c.muted)
                .clickable(enabled = count > 0) {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    // Kitaplıktaki sırayla eklenir.
                    onConfirm(all.filter { it.key in selected })
                },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (count == 0) "Parça seç" else "$count parçayı ekle",
                style = KType.Label,
                color = if (count > 0) c.bg else c.textSecondary,
            )
        }
    }
}
