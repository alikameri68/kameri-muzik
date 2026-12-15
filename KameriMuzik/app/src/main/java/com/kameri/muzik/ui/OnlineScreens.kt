package com.kameri.muzik.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Mosque
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Podcasts
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kameri.muzik.MainViewModel
import com.kameri.muzik.data.Episode
import com.kameri.muzik.data.PodcastHit
import com.kameri.muzik.data.PodcastRepo
import com.kameri.muzik.data.Prayer
import com.kameri.muzik.data.RadioRepo
import com.kameri.muzik.data.Station
import com.kameri.muzik.data.formatTime
import com.kameri.muzik.ui.theme.KType
import com.kameri.muzik.ui.theme.LocalKameriColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------- ortak parçalar

@Composable
private fun Cover(url: String, icon: ImageVector, size: Dp = 56.dp) {
    val c = LocalKameriColors.current
    Box(
        Modifier.size(size).clip(RoundedCornerShape(14.dp)).background(c.muted),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.gold, modifier = Modifier.size(size * 0.45f))
        if (url.isNotBlank()) {
            AsyncImage(model = url, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnlineRow(
    cover: @Composable () -> Unit,
    title: String,
    sub: String,
    active: Boolean,
    playing: Boolean,
    trailing: (@Composable () -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        cover()
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = KType.RowTitle, color = if (active) c.gold else c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotBlank()) Text(sub, style = KType.Body, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (trailing != null) { Spacer(Modifier.width(8.dp)); trailing() }
        else if (active) Icon(if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, contentDescription = null, tint = c.gold, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun ActionChip(icon: ImageVector, label: String, main: Boolean = false, onClick: () -> Unit) {
    val c = LocalKameriColors.current
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (main) c.gold else c.subtle)
            .border(1.dp, if (main) c.gold else c.border, CircleShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = if (main) c.bg else c.gold, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(8.dp))
        Text(label, style = KType.Label, color = if (main) c.bg else c.text)
    }
}

@Composable
private fun Empty(icon: ImageVector, title: String, body: String) {
    val c = LocalKameriColors.current
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 36.dp, vertical = 48.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, contentDescription = null, tint = c.gold, modifier = Modifier.size(44.dp))
        Spacer(Modifier.height(14.dp))
        Text(title, style = KType.Title, color = c.text, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, style = KType.Subtitle, color = c.textSecondary, textAlign = TextAlign.Center)
    }
}

@Composable
private fun InputField(value: String, hint: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    val c = LocalKameriColors.current
    Box(
        Modifier
            .padding(horizontal = 22.dp, vertical = 8.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(c.subtle)
            .border(1.dp, c.border, RoundedCornerShape(16.dp))
            .padding(horizontal = 16.dp, vertical = 15.dp),
    ) {
        if (value.isEmpty()) Text(hint, style = KType.Subtitle, color = c.textSecondary)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            textStyle = KType.Subtitle.copy(color = c.text),
            cursorBrush = SolidColor(c.gold),
            keyboardOptions = KeyboardOptions(keyboardType = keyboard),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun Spinner() {
    val c = LocalKameriColors.current
    Box(Modifier.fillMaxWidth().padding(36.dp), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(color = c.gold, strokeWidth = 2.5.dp)
    }
}

// ---------------------------------------------------------------- Radyo sekmesi

@Composable
fun RadioTab(vm: MainViewModel, bottomSpace: Dp) {
    val overlays = LocalOverlays.current
    val c = LocalKameriColors.current
    LazyColumn(contentPadding = PaddingValues(bottom = bottomSpace), modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionChip(Icons.Rounded.Search, "Radyo bul", main = true) { overlays.show(Sheet.RadioSearch(popular = false)) }
                ActionChip(Icons.Rounded.Whatshot, "Türkiye'de popüler") { overlays.show(Sheet.RadioSearch(popular = true)) }
                ActionChip(Icons.Rounded.Link, "Adresle ekle") { overlays.show(Sheet.RadioUrl) }
            }
        }
        if (vm.stations.isEmpty()) {
            item { Empty(Icons.Rounded.Radio, "Henüz radyo yok", "“Türkiye'de popüler”den ya da arayarak istediğin radyoyu ekle.") }
        } else {
            items(vm.stations, key = { it.url }) { st ->
                val active = vm.player.currentKey == st.track.key
                OnlineRow(
                    cover = { Cover(st.art, Icons.Rounded.Radio) },
                    title = st.name,
                    sub = if (active) "● CANLI" else st.sub,
                    active = active,
                    playing = vm.player.isPlaying,
                    trailing = {
                        Icon(
                            Icons.Rounded.Close, contentDescription = "Kaldır", tint = c.textSecondary,
                            modifier = Modifier.size(40.dp).clip(CircleShape).clickable { vm.removeStation(st) }.padding(9.dp),
                        )
                    },
                ) { if (active) vm.player.toggle() else vm.playStation(st) }
            }
            item {
                Text(
                    "Radyolar canlı yayın olduğundan internet bağlantısı gerekir.",
                    style = KType.Body, color = c.textSecondary,
                    modifier = Modifier.fillMaxWidth().padding(24.dp), textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
fun RadioSearchSheet(vm: MainViewModel, popular: Boolean) {
    val overlays = LocalOverlays.current
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Station>?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(popular, q) {
        if (!popular && q.trim().length < 2) { results = null; return@LaunchedEffect }
        if (!popular) delay(450)
        busy = true; error = null
        results = runCatching { if (popular) RadioRepo.popular() else RadioRepo.search(q.trim()) }
            .onFailure { error = "Radyo listesine ulaşılamadı. İnternet bağlantını kontrol et ya da “Adresle ekle”yi kullan." }
            .getOrNull()
        busy = false
    }
    KSheet {
        SheetHeader(if (popular) "Türkiye'de popüler" else "Radyo bul", "Liste radio-browser.info'dan gelir")
        if (!popular) InputField(q, "Ör. TRT Türkü, Kral, Diyanet") { q = it }
        Box(Modifier.heightIn(max = 520.dp)) {
            when {
                busy -> Spinner()
                error != null -> Text(error!!, style = KType.Subtitle, color = LocalKameriColors.current.textSecondary, modifier = Modifier.padding(24.dp))
                results != null && results!!.isEmpty() -> Text("Bulunamadı. Başka bir ad dene.", style = KType.Subtitle, color = LocalKameriColors.current.textSecondary, modifier = Modifier.padding(24.dp))
                results != null -> LazyColumn {
                    items(results!!, key = { it.url }) { st ->
                        OnlineRow(
                            cover = { Cover(st.art, Icons.Rounded.Radio, 50.dp) },
                            title = st.name, sub = st.sub, active = false, playing = false,
                            trailing = { Icon(Icons.Rounded.Add, contentDescription = "Ekle", tint = LocalKameriColors.current.gold) },
                        ) {
                            vm.playStation(st); vm.post("“${st.name}” eklendi"); overlays.close()
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun RadioUrlSheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    KSheet(scrollable = true) {
        SheetHeader("Adresle radyo ekle", "Radyonun sitesindeki “canlı dinle” bağlantısı")
        InputField(name, "Radyonun adı") { name = it }
        InputField(url, "https://…", KeyboardType.Uri) { url = it }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
            ActionChip(Icons.Rounded.PlayArrow, "Ekle ve çal", main = true) {
                val u = url.trim()
                if (!u.startsWith("http")) { vm.post("Geçerli bir yayın adresi değil"); return@ActionChip }
                vm.playStation(Station(u, name.trim().ifBlank { "Radyo" }, "Radyo", ""))
                overlays.close()
            }
        }
    }
}

// ---------------------------------------------------------------- Podcast sekmesi

@Composable
fun PodcastTab(vm: MainViewModel, bottomSpace: Dp) {
    val overlays = LocalOverlays.current
    LazyColumn(contentPadding = PaddingValues(bottom = bottomSpace), modifier = Modifier.fillMaxSize()) {
        item {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ActionChip(Icons.Rounded.Search, "Podcast bul", main = true) { overlays.show(Sheet.PodcastSearch) }
                ActionChip(Icons.Rounded.Link, "Adresle ekle") { overlays.show(Sheet.PodcastUrl) }
                if (vm.podcasts.isNotEmpty()) ActionChip(Icons.Rounded.Refresh, "Yenileri denetle") { vm.refreshPodcasts(force = true) }
            }
        }
        if (vm.podcasts.isEmpty()) {
            item { Empty(Icons.Rounded.Podcasts, "Henüz podcast yok", "“Podcast bul” ile ara ya da podcastin RSS adresini ekle. Yeni bölümler çıktığında haber veririm.") }
        } else {
            items(vm.podcasts, key = { it.id }) { p ->
                val c = LocalKameriColors.current
                OnlineRow(
                    cover = { Cover(p.image, Icons.Rounded.Podcasts) },
                    title = p.title, sub = p.author, active = false, playing = false,
                    trailing = if (p.newCount > 0) {
                        { Text("${p.newCount} yeni", style = KType.Label, color = c.bg, modifier = Modifier.clip(CircleShape).background(c.gold).padding(horizontal = 10.dp, vertical = 4.dp)) }
                    } else null,
                ) { overlays.show(Sheet.PodcastDetail(p.id)) }
            }
        }
    }
}

@Composable
fun PodcastSearchSheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    var q by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<PodcastHit>?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }
    LaunchedEffect(q) {
        if (q.trim().length < 2) { results = null; return@LaunchedEffect }
        delay(450)
        busy = true; error = false
        results = runCatching { PodcastRepo.search(q.trim()) }.onFailure { error = true }.getOrNull()
        busy = false
    }
    KSheet {
        SheetHeader("Podcast bul", "Arama Apple Podcasts dizininden yapılır")
        InputField(q, "Ör. Tarih, Felsefe, Medyascope") { q = it }
        Box(Modifier.heightIn(max = 520.dp)) {
            when {
                busy -> Spinner()
                error -> Text("Arama yapılamadı. İnternet bağlantını kontrol et.", style = KType.Subtitle, color = LocalKameriColors.current.textSecondary, modifier = Modifier.padding(24.dp))
                results != null && results!!.isEmpty() -> Text("Bulunamadı. Başka bir ad dene.", style = KType.Subtitle, color = LocalKameriColors.current.textSecondary, modifier = Modifier.padding(24.dp))
                results != null -> LazyColumn {
                    items(results!!, key = { it.feed }) { h ->
                        OnlineRow(
                            cover = { Cover(h.image, Icons.Rounded.Podcasts, 50.dp) },
                            title = h.title, sub = h.author, active = false, playing = false,
                            trailing = { Icon(Icons.Rounded.Add, contentDescription = "Abone ol", tint = LocalKameriColors.current.gold) },
                        ) {
                            scope.launch {
                                vm.post("Podcast okunuyor…")
                                val p = vm.subscribe(h.feed)
                                if (p != null) overlays.show(Sheet.PodcastDetail(p.id))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PodcastUrlSheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    KSheet(scrollable = true) {
        SheetHeader("Adresle podcast ekle", "Podcastin sitesindeki RSS bağlantısı")
        InputField(url, "https://…/feed.xml", KeyboardType.Uri) { url = it }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
            ActionChip(Icons.Rounded.Add, "Abone ol", main = true) {
                val u = url.trim()
                if (!u.startsWith("http")) { vm.post("Geçerli bir podcast adresi değil"); return@ActionChip }
                scope.launch {
                    vm.post("Podcast okunuyor…")
                    val p = vm.subscribe(u)
                    if (p != null) overlays.show(Sheet.PodcastDetail(p.id))
                }
            }
        }
    }
}

private fun ago(t: Long): String {
    if (t <= 0) return ""
    val d = ((System.currentTimeMillis() - t) / 86_400_000L).toInt()
    return when {
        d <= 0 -> "bugün"
        d == 1 -> "dün"
        d < 30 -> "$d gün önce"
        else -> SimpleDateFormat("d MMM yyyy", Locale("tr")).format(Date(t))
    }
}

@Composable
fun PodcastDetailSheet(vm: MainViewModel, id: String) {
    val c = LocalKameriColors.current
    val overlays = LocalOverlays.current
    val p = vm.podcasts.firstOrNull { it.id == id } ?: run { LaunchedEffect(Unit) { overlays.close() }; return }
    var eps by remember(id) { mutableStateOf(vm.episodes(p)) }
    LaunchedEffect(id) {
        runCatching { PodcastRepo.fetch(p.feed) }.getOrNull()?.let { eps = it.second }
    }
    KSheet {
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(p.image, Icons.Rounded.Podcasts, 76.dp)
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(p.title, style = KType.Title, color = c.text, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (p.author.isNotBlank()) Text(p.author, style = KType.Body, color = c.textSecondary, maxLines = 1)
            }
        }
        if (eps.isEmpty()) Spinner()
        LazyColumn(Modifier.heightIn(max = 480.dp)) {
            items(eps, key = { it.url }) { ep: Episode ->
                val key = ep.track(p).key
                val pos = vm.podPositions[key]
                val active = vm.player.currentKey == key
                val pct = if (pos != null && pos[1] > 0) (pos[0] * 100 / pos[1]).toInt().coerceIn(0, 100) else 0
                val info = listOf(
                    ago(ep.date),
                    if (ep.durationMs > 0) formatTime(ep.durationMs) else "",
                    when { pos != null && pos[2] == 1L -> "✓ dinlendi"; pct > 0 -> "%$pct dinlendi"; else -> "" },
                ).filter { it.isNotBlank() }.joinToString(" · ")
                OnlineRow(
                    cover = {}, title = ep.title, sub = info, active = active, playing = vm.player.isPlaying,
                ) { if (active) vm.player.toggle() else { vm.playEpisode(p, ep); overlays.close() } }
            }
        }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp)) {
            ActionChip(Icons.Rounded.Close, "Aboneliği bırak") { vm.unsubscribe(p); overlays.close() }
        }
    }
}

// ---------------------------------------------------------------- Ezan vakti

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EzanSheet(vm: MainViewModel) {
    val c = LocalKameriColors.current
    var pick by remember { mutableStateOf(false) }
    val times = remember(vm.ezanCity) { Prayer.times(vm.ezanCity) }
    KSheet {
        SheetHeader("Ezan vaktinde", "Müzik kısılır ya da durur, sonra kendiliğinden devam eder")
        FlowRow(
            Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("off" to "Kapalı", "kis" to "Müziği kıs", "dur" to "Duraklat").forEach { (k, label) ->
                ChoiceChip(label, vm.ezanMode == k) { vm.changeEzanMode(k) }
            }
        }
        SheetItem(Icons.Rounded.Mosque, "Şehir: ${vm.ezanCity}", tint = c.gold) { pick = !pick }
        if (pick) {
            LazyColumn(Modifier.heightIn(max = 300.dp)) {
                items(Prayer.cities.keys.toList()) { city ->
                    Text(
                        city,
                        style = KType.Subtitle,
                        color = if (city == vm.ezanCity) c.gold else c.text,
                        modifier = Modifier.fillMaxWidth().clickable { vm.changeEzanCity(city); pick = false }.padding(horizontal = 30.dp, vertical = 12.dp),
                    )
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Prayer.names.forEach { (k, label) ->
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(c.subtle).padding(vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(label, style = KType.Time, color = c.textSecondary)
                    Text(Prayer.hm(times[k] ?: Double.NaN), style = KType.RowTitle, color = c.text)
                }
            }
        }
        Text(
            "Vakitler telefonda, seçtiğin şehre göre yaklaşık hesaplanır; Diyanet takviminden bir iki dakika farklı olabilir. Ezan süresince (yaklaşık 8 dakika) etkili olur.",
            style = KType.Body, color = c.textSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
        )
    }
}

// ---------------------------------------------------------------- Yapay zekâ

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiListSheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    val scope = rememberCoroutineScope()
    var want by remember { mutableStateOf("") }
    KSheet(scrollable = true) {
        SheetHeader("Bana liste kur", "Kitaplığından, isteğine göre")
        InputField(want, "Ör. Bozkır havası, türküler, 1 saat") { want = it }
        FlowRow(
            Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            listOf("Sabah yürüyüşü için enerjik", "Ders çalışırken sakin", "Hüzünlü akşam", "Yolculuk", "Uzun süredir dinlemediğim güzeller")
                .forEach { idea -> ChoiceChip(idea, want == idea) { want = idea } }
        }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (vm.aiBusy) {
                CircularProgressIndicator(color = LocalKameriColors.current.gold, strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
                Spacer(Modifier.width(12.dp))
                Text("Liste kuruluyor…", style = KType.Subtitle, color = LocalKameriColors.current.textSecondary)
            } else {
                ActionChip(Icons.Rounded.Add, "Listeyi kur", main = true) {
                    if (want.isBlank()) return@ActionChip
                    scope.launch {
                        val id = vm.aiPlaylist(want.trim())
                        if (id != null) { overlays.close(); overlays.openList = ListRef.User(id) }
                    }
                }
            }
        }
        Text(
            "Yalnız şarkı adları, sanatçılar ve dinlenme sayıları Google'a gönderilir; ses gönderilmez.",
            style = KType.Body, color = LocalKameriColors.current.textSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
        )
    }
}

@Composable
fun AiKeySheet(vm: MainViewModel) {
    val overlays = LocalOverlays.current
    var key by remember { mutableStateOf(vm.geminiKey) }
    KSheet(scrollable = true) {
        SheetHeader("Gemini anahtarı", "aistudio.google.com/apikey adresinden ücretsiz alınır")
        InputField(key, "AIza…") { key = it }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ActionChip(Icons.Rounded.Add, "Kaydet", main = true) {
                vm.changeGeminiKey(key)
                overlays.show(if (key.isBlank()) Sheet.Settings else Sheet.AiList)
            }
            if (vm.geminiKey.isNotBlank()) ActionChip(Icons.Rounded.Close, "Sil") { vm.changeGeminiKey(""); key = "" }
        }
        Text(
            "Anahtar yalnız bu telefonda saklanır.",
            style = KType.Body, color = LocalKameriColors.current.textSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 6.dp),
        )
    }
}
