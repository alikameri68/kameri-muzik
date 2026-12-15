package com.kameri.muzik.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.RemoveCircleOutline
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kameri.muzik.MainViewModel
import com.kameri.muzik.data.MediaRepository
import com.kameri.muzik.data.Track
import com.kameri.muzik.data.formatTime
import com.kameri.muzik.ui.theme.KType
import com.kameri.muzik.ui.theme.LocalKameriColors
import com.kameri.muzik.ui.theme.ThemeMode
import kotlinx.coroutines.delay

/** Hangi panel açıksa onu çizer. AppRoot'un en üstünde bir kez yer alır. */
@Composable
fun SheetHost(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    when (val sheet = overlays.sheet) {
        null -> Unit
        is Sheet.TrackActions -> TrackActionsSheet(vm, sheet)
        is Sheet.AddToPlaylist -> AddToPlaylistSheet(vm, sheet.tracks)
        is Sheet.NewPlaylist -> NameDialog(
            title = "Yeni çalma listesi",
            initial = "",
            confirm = "Oluştur",
            onDismiss = overlays::close,
        ) { name ->
            val id = vm.createPlaylist(name, sheet.initial)
            overlays.close()
            if (sheet.initial.isEmpty()) overlays.openList = ListRef.User(id)
        }
        is Sheet.Rename -> NameDialog(
            title = "Listeyi yeniden adlandır",
            initial = vm.playlist(sheet.id)?.name.orEmpty(),
            confirm = "Kaydet",
            onDismiss = overlays::close,
        ) { name ->
            vm.renamePlaylist(sheet.id, name)
            overlays.close()
        }
        is Sheet.ConfirmDelete -> ConfirmDeleteDialog(vm, sheet.id)
        Sheet.Settings -> SettingsSheet(vm)
        Sheet.SleepTimer -> SleepTimerSheet(vm)
        Sheet.Speed -> SpeedSheet(vm)
        Sheet.Queue -> QueueSheet(vm)
        Sheet.Lyrics -> LyricsScreen(vm)
        Sheet.Equalizer -> EqualizerSheet()
        is Sheet.RadioSearch -> RadioSearchSheet(vm, sheet.popular)
        Sheet.RadioUrl -> RadioUrlSheet(vm)
        Sheet.PodcastSearch -> PodcastSearchSheet(vm)
        Sheet.PodcastUrl -> PodcastUrlSheet(vm)
        is Sheet.PodcastDetail -> PodcastDetailSheet(vm, sheet.id)
        Sheet.Ezan -> EzanSheet(vm)
        Sheet.AiList -> AiListSheet(vm)
        Sheet.AiKey -> AiKeySheet(vm)
        Sheet.Health -> HealthSheet(vm)
    }
}

// Ortak parçalar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KSheet(scrollable: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val c = LocalKameriColors.current
    val overlays = LocalOverlays.current
    ModalBottomSheet(
        onDismissRequest = overlays::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = c.card,
        contentColor = c.text,
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 6.dp)
                    .size(width = 36.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(c.border)
            )
        },
    ) {
        // Uzun sayfalar büyük yazıda ekrana sığmayabilir; kaydırılabilir olsun.
        val scroll = if (scrollable) Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()) else Modifier
        Column(Modifier.then(scroll).padding(bottom = 16.dp), content = content)
    }
}

@Composable
internal fun SheetHeader(title: String, subtitle: String? = null, track: Track? = null) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (track != null) {
            Artwork(track, Modifier.size(48.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.RowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (subtitle != null) {
                Text(subtitle, style = KType.Body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Box(
        Modifier
            .padding(vertical = 6.dp)
            .fillMaxWidth()
            .height(1.dp)
            .background(c.border)
    )
}

@Composable
internal fun SheetItem(
    icon: ImageVector,
    label: String,
    tint: Color = LocalKameriColors.current.text,
    trailing: (@Composable () -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 22.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (tint == c.text) c.textSecondary else tint, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(18.dp))
        Text(label, style = KType.Subtitle, color = tint, modifier = Modifier.weight(1f))
        trailing?.invoke()
    }
}

@Composable
internal fun SectionLabel(text: String) {
    val c = LocalKameriColors.current
    Text(
        text.uppercase(java.util.Locale("tr")),
        style = KType.Caps,
        color = c.gold,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 6.dp),
    )
}

@Composable
fun KSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalKameriColors.current
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = c.bg,
            checkedTrackColor = c.gold,
            uncheckedThumbColor = c.textSecondary,
            uncheckedTrackColor = c.muted,
            uncheckedBorderColor = c.border,
        ),
    )
}

@Composable
fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val c = LocalKameriColors.current
    Text(
        label,
        style = KType.Label,
        color = if (selected) c.bg else c.text,
        modifier = Modifier
            .clip(CircleShape)
            .background(if (selected) c.gold else c.subtle)
            .border(1.dp, if (selected) c.gold else c.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    )
}

// Parça seçenekleri

@Composable
private fun TrackActionsSheet(vm: MainViewModel, sheet: Sheet.TrackActions) {
    val overlays = LocalOverlays.current
    val c = LocalKameriColors.current
    val track = sheet.track
    val favorite = track.key in vm.favorites
    val inList = sheet.inList?.let { vm.playlist(it) }
    KSheet(scrollable = true) {
        SheetHeader(track.title, "${track.artist} · ${formatTime(track.durationMs)}", track)
        SheetItem(Icons.AutoMirrored.Rounded.QueueMusic, "Sıradaki olarak çal") {
            vm.playNext(track); overlays.close()
        }
        SheetItem(Icons.Rounded.Add, "Sıranın sonuna ekle") {
            vm.enqueue(listOf(track)); overlays.close()
        }
        SheetItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Çalma listesine ekle") {
            overlays.show(Sheet.AddToPlaylist(listOf(track)))
        }
        SheetItem(
            if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            if (favorite) "Beğenilerden çıkar" else "Beğen",
            tint = if (favorite) c.gold else c.text,
        ) {
            vm.toggleFavorite(track); overlays.close()
        }
        if (inList != null) {
            val size = inList.keys.size
            if (sheet.index > 0) {
                SheetItem(Icons.Rounded.ArrowUpward, "Yukarı taşı") {
                    vm.movePlaylistTrack(inList.id, sheet.index, sheet.index - 1); overlays.close()
                }
            }
            if (sheet.index in 0 until size - 1) {
                SheetItem(Icons.Rounded.ArrowDownward, "Aşağı taşı") {
                    vm.movePlaylistTrack(inList.id, sheet.index, sheet.index + 1); overlays.close()
                }
            }
            SheetItem(Icons.Rounded.RemoveCircleOutline, "Bu listeden çıkar") {
                vm.removeFromPlaylist(inList.id, track)
                vm.post("“${inList.name}” listesinden çıkarıldı")
                overlays.close()
            }
        }
    }
}

// Listeye ekleme

@Composable
private fun AddToPlaylistSheet(vm: MainViewModel, tracks: List<Track>) {
    val overlays = LocalOverlays.current
    val c = LocalKameriColors.current
    val haptic = LocalHapticFeedback.current
    val single = tracks.singleOrNull()
    KSheet {
        SheetHeader(
            "Çalma listesine ekle",
            if (single != null) single.title else "${tracks.size} parça",
        )
        SheetItem(Icons.Rounded.Add, "Yeni liste oluştur", tint = c.gold) {
            overlays.show(Sheet.NewPlaylist(tracks))
        }
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(vm.playlists, key = { it.id }) { list ->
                val contains = single != null && single.key in list.keys
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (single != null) vm.togglePlaylistTrack(list.id, single)
                            else vm.addToPlaylist(list.id, tracks)
                            if (single == null) overlays.close()
                        }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PlaylistCover(vm.tracksOf(list), Modifier.size(44.dp), corner = 10.dp)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(list.name, style = KType.RowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${list.keys.size} parça", style = KType.Body, color = c.textSecondary)
                    }
                    if (contains) {
                        Icon(Icons.Rounded.Check, contentDescription = "Listede", tint = c.gold)
                    }
                }
            }
        }
        if (vm.playlists.isEmpty()) {
            Text(
                "Henüz çalma listen yok. İlkini oluştur, sevdiğin parçaları bir araya topla.",
                style = KType.Body,
                color = c.textSecondary,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            )
        }
    }
}

// Ad girme

@Composable
private fun NameDialog(
    title: String,
    initial: String,
    confirm: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
) {
    val c = LocalKameriColors.current
    var text by remember { mutableStateOf(initial) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(120)
        runCatching { focus.requestFocus() }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = c.card,
        shape = RoundedCornerShape(24.dp),
        title = { Text(title, style = KType.Title.copy(fontSize = KType.Title.fontSize * 0.8f), color = c.text) },
        text = {
            BasicTextField(
                value = text,
                onValueChange = { if (it.length <= 60) text = it },
                singleLine = true,
                textStyle = KType.Subtitle.copy(color = c.text),
                cursorBrush = SolidColor(c.gold),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onConfirm(text) }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus),
                decorationBox = { inner ->
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(c.subtle)
                            .border(1.dp, c.gold.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(horizontal = 14.dp, vertical = 14.dp)
                    ) {
                        if (text.isEmpty()) {
                            Text("Ör. Yol şarkıları", style = KType.Subtitle, color = c.textSecondary)
                        }
                        inner()
                    }
                },
            )
        },
        confirmButton = {
            Text(
                confirm,
                style = KType.Label,
                color = if (text.isNotBlank()) c.bg else c.textSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (text.isNotBlank()) c.gold else c.muted)
                    .clickable(enabled = text.isNotBlank()) { onConfirm(text) }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        },
        dismissButton = {
            Text(
                "Vazgeç",
                style = KType.Label,
                color = c.textSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        },
    )
}

@Composable
private fun ConfirmDeleteDialog(vm: MainViewModel, id: Long) {
    val overlays = LocalOverlays.current
    val c = LocalKameriColors.current
    val list = vm.playlist(id)
    if (list == null) {
        LaunchedEffect(id) { overlays.close() }
        return
    }
    AlertDialog(
        onDismissRequest = overlays::close,
        containerColor = c.card,
        shape = RoundedCornerShape(24.dp),
        title = { Text("Liste silinsin mi?", style = KType.RowTitle.copy(fontSize = KType.Title.fontSize * 0.8f), color = c.text) },
        text = {
            Text(
                "“${list.name}” silinecek. Parçaların kendisi cihazında kalır.",
                style = KType.Subtitle,
                color = c.textSecondary,
            )
        },
        confirmButton = {
            Text(
                "Sil",
                style = KType.Label,
                color = Color.White,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color(0xFFC2453B))
                    .clickable {
                        overlays.close()
                        if (overlays.openList == ListRef.User(id)) overlays.openList = null
                        vm.deletePlaylist(id)
                    }
                    .padding(horizontal = 20.dp, vertical = 10.dp),
            )
        },
        dismissButton = {
            Text(
                "Vazgeç",
                style = KType.Label,
                color = c.textSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = overlays::close)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            )
        },
    )
}

// Ayarlar

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingsSheet(vm: MainViewModel) {
    val c = LocalKameriColors.current
    val overlays = LocalOverlays.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val restore = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val text = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } }.getOrNull()
            if (text != null) { vm.importBackup(text); overlays.close() } else vm.post("Dosya okunamadı")
        }
    }
    KSheet(scrollable = true) {
        SheetHeader("Ayarlar", "${vm.tracks.count { !it.isVideo }} parça · ${vm.tracks.count { it.isVideo }} video · ${vm.playlists.size} liste")

        SectionLabel("Görünüm")
        FlowRow(
            Modifier.padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ThemeMode.entries.forEach { mode ->
                ChoiceChip(mode.label, vm.themeMode == mode) { vm.setTheme(mode) }
            }
        }

        Spacer(Modifier.height(6.dp))
        SectionLabel("Yazı boyutu")
        FlowRow(
            Modifier.padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Normal" to 1f, "Büyük" to 1.15f, "Çok büyük" to 1.3f).forEach { (label, v) ->
                ChoiceChip(label, kotlin.math.abs(vm.textScale - v) < 0.01f) { vm.changeTextScale(v) }
            }
        }

        SectionLabel("Ses")
        SheetItem(Icons.Rounded.GraphicEq, "Ekolayzır ve ses güçlendirme", tint = c.gold) {
            overlays.show(Sheet.Equalizer)
        }

        SheetItem(Icons.Rounded.Mosque, "Ezan vaktinde: " + when (vm.ezanMode) { "kis" -> "müziği kıs"; "dur" -> "duraklat"; else -> "kapalı" }, tint = c.gold) {
            overlays.show(Sheet.Ezan)
        }

        SectionLabel("Yapay zekâ")
        SheetItem(Icons.Rounded.AutoAwesome, "Bana liste kur", tint = c.gold) {
            overlays.show(if (vm.geminiKey.isBlank()) Sheet.AiKey else Sheet.AiList)
        }
        SheetItem(Icons.Rounded.Key, if (vm.geminiKey.isBlank()) "Gemini anahtarı ekle (ücretsiz)" else "Gemini anahtarı: kayıtlı") {
            overlays.show(Sheet.AiKey)
        }

        SectionLabel("Yedek")
        SheetItem(Icons.Rounded.Restore, "2.x yedeğinden geri yükle", tint = c.gold) {
            restore.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*"))
        }

        SectionLabel("Kitaplık")
        ToggleRow(
            title = "Otomatik tarama",
            body = "Cihaza yeni müzik ya da video eklendiğinde kitaplık kendiliğinden güncellenir.",
            checked = vm.autoScan,
            onChange = vm::changeAutoScan,
        )
        ToggleRow(
            title = "Kısa sesleri gizle",
            body = "${MediaRepository.SHORT_AUDIO_MS / 1000} saniyeden kısa kayıtlar (sesli notlar, bildirim sesleri) listelenmez.",
            checked = vm.hideShortAudio,
            onChange = vm::changeHideShortAudio,
        )
        SheetItem(Icons.Rounded.Sync, if (vm.loading) "Taranıyor…" else "Şimdi tara", tint = c.gold) {
            vm.refresh()
        }
        SheetItem(Icons.Rounded.CleaningServices, "Kitaplık bakımı: kopyalar ve gereksiz dosyalar", tint = c.gold) {
            overlays.show(Sheet.Health)
        }
    }
}

@Composable
internal fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onChange(!checked) }
            .padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.RowTitle, color = c.text)
            Spacer(Modifier.height(2.dp))
            Text(body, style = KType.Body, color = c.textSecondary)
        }
        Spacer(Modifier.width(14.dp))
        KSwitch(checked, onChange)
    }
}

// Uyku zamanlayıcısı

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SleepTimerSheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    val c = LocalKameriColors.current
    val timer = vm.sleep
    val remaining by produceState(0L, timer) {
        while (true) {
            value = ((timer?.endsAt ?: 0L) - System.currentTimeMillis()).coerceAtLeast(0L)
            delay(1000)
        }
    }
    KSheet(scrollable = true) {
        SheetHeader(
            "Uyku zamanlayıcısı",
            when {
                timer == null -> "Müzik seçtiğin sürede sesi kısarak dursun"
                timer.endOfTrack -> "Bu parça bitince duracak"
                else -> "${formatTime(remaining)} sonra duracak"
            },
        )
        FlowRow(
            Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(5, 15, 30, 45, 60, 90).forEach { m ->
                ChoiceChip("$m dk", false) { vm.startSleepTimer(m); overlays.close() }
            }
            ChoiceChip("Parça bitince", timer?.endOfTrack == true) { vm.sleepAtEndOfTrack(); overlays.close() }
        }
        if (timer != null) {
            SheetItem(Icons.Rounded.Close, "Zamanlayıcıyı kapat", tint = c.gold) {
                vm.cancelSleepTimer(); overlays.close()
            }
        } else {
            Spacer(Modifier.height(4.dp))
            Row(
                Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Bedtime, null, tint = c.textSecondary, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text("Son saniyelerde ses yavaşça kısılır, uykun bölünmez.", style = KType.Body, color = c.textSecondary)
            }
        }
    }
}

// Çalma hızı

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SpeedSheet(vm: MainViewModel) {
    val speed = vm.player.speed
    KSheet(scrollable = true) {
        SheetHeader("Çalma hızı", "Perde korunur; ses incelip kalınlaşmaz")
        FlowRow(
            Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                ChoiceChip(speedLabel(s), kotlin.math.abs(speed - s) < 0.01f) { vm.player.changeSpeed(s) }
            }
        }
    }
}

fun speedLabel(s: Float): String =
    (if (s % 1f == 0f) s.toInt().toString() else s.toString().replace('.', ',')) + "×"

// Sıradakiler

@Composable
private fun QueueSheet(vm: MainViewModel) {
    val c = LocalKameriColors.current
    val haptic = LocalHapticFeedback.current
    // Sıra servisin içinde; değişiklikleri izlemek için çalan parça ve sıra uzunluğuna bağlanır.
    val (queue, currentIndex) = remember(vm.player.currentKey, vm.player.queueSize, vm.byKey) { vm.queue() }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    val overlays = LocalOverlays.current
    KSheet {
        SheetHeader("Sıradakiler", "${queue.size} parça · ${formatTime(queue.drop(currentIndex).sumOf { it.durationMs })} kaldı")
        LazyColumn(state = listState, modifier = Modifier.heightIn(max = 520.dp)) {
            itemsIndexed(queue, key = { i, t -> "$i-${t.key}" }) { index, track ->
                val isCurrent = index == currentIndex
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            vm.player.skipToQueueIndex(index)
                        }
                        .background(if (isCurrent) c.gold.copy(alpha = 0.08f) else Color.Transparent)
                        .padding(start = 22.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Artwork(track, Modifier.size(42.dp), corner = 9.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            track.title,
                            style = KType.RowTitle,
                            color = if (isCurrent) c.gold else if (index < currentIndex) c.textSecondary else c.text,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(track.artist, style = KType.Body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (isCurrent) {
                        Rosette(c.gold, Modifier.size(18.dp), spinning = vm.player.isPlaying)
                        Spacer(Modifier.width(14.dp))
                    } else {
                        IconButton(onClick = { vm.player.removeFromQueue(index) }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Sıradan çıkar", tint = c.textSecondary, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
        if (queue.isNotEmpty()) {
            SheetItem(Icons.AutoMirrored.Rounded.PlaylistAdd, "Sırayı liste olarak kaydet", tint = c.gold) {
                overlays.show(Sheet.NewPlaylist(queue))
            }
        }
    }
}

// Kısa bildirim

/** Ekranın üstünde kısa süre görünen altın çizgili bildirim. */
@Composable
fun NoticeHost(vm: MainViewModel, modifier: Modifier = Modifier) {
    val c = LocalKameriColors.current
    val notice = vm.notice
    var shown by remember { mutableStateOf(notice) }
    LaunchedEffect(notice?.id) {
        if (notice != null) {
            shown = notice
            delay(2600)
            vm.dismissNotice(notice.id)
        }
    }
    AnimatedVisibility(
        visible = notice != null,
        enter = fadeIn() + slideInVertically { -it },
        exit = fadeOut() + slideOutVertically { -it },
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 8.dp),
    ) {
        Row(
            Modifier
                .clip(CircleShape)
                .background(if (c.isDark) c.muted else c.text)
                .border(1.dp, c.gold.copy(alpha = 0.45f), CircleShape)
                .padding(horizontal = 18.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Rosette(c.gold, Modifier.size(16.dp))
            Spacer(Modifier.width(10.dp))
            Text(shown?.text.orEmpty(), style = KType.Label, color = if (c.isDark) c.text else c.bg)
        }
    }
}


// Ekolayzır

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EqualizerSheet() {
    val c = LocalKameriColors.current
    val fx = com.kameri.muzik.playback.SoundFx
    KSheet(scrollable = true) {
        SheetHeader("Ekolayzır", if (fx.available) "Telefonun ses motorunda işlenir; kalite kaybı olmaz" else "Bir şarkı çalınca ayarlar etkin olur")
        ToggleRow(
            title = "Ses efektleri",
            body = "Kapalıyken ses hiçbir işlemden geçmeden, olduğu gibi çalar.",
            checked = fx.enabled,
            onChange = fx::changeEnabled,
        )
        ToggleRow(
            title = "Karaoke",
            body = "Şarkıcının sesini kısar, müziği bırakır. Çoğu stüdyo kaydında işe yarar; tek kanallı ve canlı kayıtlarda etkisi az olur.",
            checked = com.kameri.muzik.playback.Karaoke.on,
            onChange = { com.kameri.muzik.playback.Karaoke.change(it) },
        )
        SectionLabel("Hazır ayarlar")
        FlowRow(
            Modifier.padding(horizontal = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            fx.presets.forEach { (name, _) ->
                ChoiceChip(name, fx.enabled && fx.preset == name) { fx.choosePreset(name) }
            }
            if (fx.preset == "Özel") ChoiceChip("Özel", fx.enabled) { }
        }
        if (fx.levels.isNotEmpty()) {
            SectionLabel("Bantlar")
            fx.levels.forEachIndexed { i, mb ->
                val hz = fx.bandHz.getOrElse(i) { 0 }
                EqSlider(
                    label = if (hz >= 1000) "${"%.1f".format(hz / 1000f).replace(".0", "")} kHz" else "$hz Hz",
                    value = mb.toFloat(),
                    range = fx.minMb.toFloat()..fx.maxMb.toFloat(),
                    valueText = (if (mb > 0) "+" else "") + "%.1f".format(mb / 100f) + " dB",
                ) { fx.changeBand(i, it.toInt()) }
            }
        }
        SectionLabel("Güçlendirme")
        EqSlider("Bas", fx.bassStrength.toFloat(), 0f..1000f, "%${fx.bassStrength / 10}") { fx.changeBass(it.toInt()) }
        EqSlider("Ses yükseltme", fx.boostMb.toFloat(), 0f..900f, "+" + "%.1f".format(fx.boostMb / 100f) + " dB") { fx.changeBoost(it.toInt()) }
        Text(
            "Ses yükseltme, sessiz kaydedilmiş parçalar içindir; çok açarsan ses bozulabilir.",
            style = KType.Body,
            color = c.textSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
        )
    }
}

@Composable
internal fun EqSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    val c = LocalKameriColors.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 2.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = KType.Label, color = c.text, modifier = Modifier.weight(1f))
            Text(valueText, style = KType.Time, color = c.textSecondary)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = c.gold,
                activeTrackColor = c.gold,
                inactiveTrackColor = c.muted,
            ),
        )
    }
}
