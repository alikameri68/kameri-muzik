package com.kameri.muzik.ui

import android.app.Activity
import android.app.RecoverableSecurityException
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kameri.muzik.MainViewModel
import com.kameri.muzik.data.Track
import com.kameri.muzik.data.formatTime
import com.kameri.muzik.ui.theme.KType
import com.kameri.muzik.ui.theme.LocalKameriColors

private enum class HealthTab(val label: String) { COPIES("Kopyalar"), UNTAGGED("Etiketsiz"), SHORT("Çok kısa") }

/** Kitaplık bakımı: kopya parçalar, etiketsiz dosyalar, çok kısa kayıtlar. Seçilenler telefondan silinebilir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HealthSheet(vm: MainViewModel) {
    val c = LocalKameriColors.current
    val ctx = LocalContext.current
    val groups = remember(vm.tracks, vm.playCounts) { vm.duplicateGroups() }
    val untagged = remember(vm.tracks) { vm.untaggedTracks() }
    val short = remember(vm.tracks) { vm.shortTracks() }
    var tab by remember { mutableStateOf(HealthTab.COPIES) }
    // Kopyalarda her grubun ilki (en çok dinlenen) saklanır, gerisi seçili gelir.
    var selected by remember(groups) { mutableStateOf(groups.flatMap { it.drop(1) }.map { it.key }.toSet()) }
    var pending by remember { mutableStateOf<List<Track>>(emptyList()) }

    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        if (r.resultCode == Activity.RESULT_OK && pending.isNotEmpty()) {
            if (Build.VERSION.SDK_INT >= 30) vm.afterDelete(pending)
            else {
                // Android 10: izin verildi, şimdi tek tek silinir
                val done = pending.filter { t -> runCatching { ctx.contentResolver.delete(t.uri, null, null) > 0 }.getOrDefault(false) }
                if (done.isNotEmpty()) vm.afterDelete(done)
            }
            selected = selected - pending.map { it.key }.toSet()
        }
        pending = emptyList()
    }

    fun delete(list: List<Track>) {
        if (list.isEmpty()) return
        pending = list
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                val pi = MediaStore.createDeleteRequest(ctx.contentResolver, list.map { it.uri })
                deleter.launch(IntentSenderRequest.Builder(pi.intentSender).build())
            } else {
                val done = ArrayList<Track>()
                for (t in list) {
                    try {
                        if (ctx.contentResolver.delete(t.uri, null, null) > 0) done += t
                    } catch (e: SecurityException) {
                        if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
                            pending = list - done.toSet()
                            if (done.isNotEmpty()) vm.afterDelete(done)
                            deleter.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
                            return
                        } else throw e
                    }
                }
                if (done.isNotEmpty()) vm.afterDelete(done)
                pending = emptyList()
            }
        } catch (_: Throwable) {
            pending = emptyList()
            vm.post("Bu dosyalar silinemedi")
        }
    }

    val shown: List<Track> = when (tab) {
        HealthTab.COPIES -> groups.flatten()
        HealthTab.UNTAGGED -> untagged
        HealthTab.SHORT -> short
    }
    val chosen = shown.filter { it.key in selected }

    KSheet {
        SheetHeader(
            "Kitaplık bakımı",
            "${groups.sumOf { it.size - 1 }} kopya · ${untagged.size} etiketsiz · ${short.size} çok kısa",
        )
        FlowRow(Modifier.padding(horizontal = 22.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            HealthTab.entries.forEach { t -> ChoiceChip(t.label, tab == t) { tab = t } }
        }
        Text(
            when (tab) {
                HealthTab.COPIES -> "Aynı ad, sanatçı ve süreye sahip parçalar. Her grubun en çok dinleneni korunur; diğerleri seçili gelir."
                HealthTab.UNTAGGED -> "Sanatçı bilgisi olmayan dosyalar. Dinleyip gereksizleri seçebilirsin."
                HealthTab.SHORT -> "30 saniyeden kısa kayıtlar: çoğu sesli not ya da bildirim sesidir."
            },
            style = KType.Body, color = c.textSecondary,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 8.dp),
        )
        if (shown.isEmpty()) {
            Text(
                "Temiz, burada bir şey yok.",
                style = KType.Subtitle, color = c.text,
                modifier = Modifier.padding(horizontal = 22.dp, vertical = 28.dp),
            )
        } else {
            LazyColumn(Modifier.weight(1f, fill = false).heightIn(max = 520.dp)) {
                if (tab == HealthTab.COPIES) {
                    groups.forEachIndexed { gi, g ->
                        item(key = "h$gi") {
                            Text(
                                "${g.first().title} · ${g.first().artist}",
                                style = KType.Caps, color = c.gold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = 22.dp, end = 22.dp, top = 14.dp, bottom = 4.dp),
                            )
                        }
                        g.forEachIndexed { i, t ->
                            item(key = "g$gi-$i-${t.key}") {
                                HealthRow(t, t.key in selected, keep = i == 0 && t.key !in selected, vm = vm) {
                                    selected = if (t.key in selected) selected - t.key else selected + t.key
                                }
                            }
                        }
                    }
                } else {
                    shown.forEachIndexed { i, t ->
                        item(key = "t$i-${t.key}") {
                            HealthRow(t, t.key in selected, keep = false, vm = vm) {
                                selected = if (t.key in selected) selected - t.key else selected + t.key
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (chosen.isEmpty()) "Silmek istediklerine dokun" else "${chosen.size} dosya seçili",
                    style = KType.Body, color = c.textSecondary, modifier = Modifier.weight(1f),
                )
                Box(
                    Modifier.clip(RoundedCornerShape(50))
                        .background(if (chosen.isEmpty()) c.muted else c.gold)
                        .clickable(enabled = chosen.isNotEmpty()) { delete(chosen) }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                ) {
                    Text("Telefondan sil", style = KType.Label, color = if (chosen.isEmpty()) c.textSecondary else c.bg)
                }
            }
        }
    }
}

@Composable
private fun HealthRow(track: Track, checked: Boolean, keep: Boolean, vm: MainViewModel, onToggle: () -> Unit) {
    val c = LocalKameriColors.current
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onToggle).padding(horizontal = 22.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (checked) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (checked) c.gold else c.textSecondary,
            modifier = Modifier.size(24.dp),
        )
        Spacer(Modifier.width(14.dp))
        Artwork(track, Modifier.size(44.dp).clickable { vm.play(listOf(track), 0) })
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(track.title, style = KType.RowTitle, color = c.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val plays = vm.playCounts[track.key] ?: 0
            Text(
                listOf(
                    formatTime(track.durationMs),
                    track.album.ifBlank { null },
                    if (plays > 0) "$plays kez dinlendi" else null,
                    if (keep) "korunur" else null,
                ).filterNotNull().joinToString(" · "),
                style = KType.Body, color = if (keep) c.gold else c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
