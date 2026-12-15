package com.kameri.muzik.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kameri.muzik.CrashLog

/** Bir önceki açılışta çökme ya da donma olduysa kaydını gösterir; tek dokunuşla gönderilebilir. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrashScreen(text: String, onContinue: () -> Unit, onReset: () -> Unit) {
    val ctx = LocalContext.current
    val bg = Color(0xFF0F1312); val fg = Color(0xFFE6E4DF); val gold = Color(0xFFE8C547); val soft = fg.copy(alpha = 0.12f)
    var confirmReset by remember { mutableStateOf(false) }
    Column(
        Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding().padding(20.dp),
    ) {
        Text("Bir sorun oldu", color = fg, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Uygulama geçen açılışta kapandı. “GitHub'a gönder”e basıp açılan sayfada “Submit new issue” de; kayıt bana ulaşır ve hatayı düzeltirim. Olmazsa ekran görüntüsü al.",
            color = fg.copy(alpha = 0.8f), fontSize = 16.sp, lineHeight = 22.sp,
        )
        Spacer(Modifier.height(14.dp))
        SelectionContainer(
            Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF1A211F)),
        ) {
            Text(
                text, color = fg, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.verticalScroll(rememberScrollState()).padding(12.dp),
            )
        }
        Spacer(Modifier.height(14.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("GitHub'a gönder", gold, bg) { runCatching { ctx.startActivity(CrashLog.reportIntent(text)) } }
            Pill("Paylaş", soft, fg) {
                runCatching { ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
            }
            Pill("Kopyala", soft, fg) {
                (ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("hata", text))
            }
            Pill("Uygulamayı aç", soft, fg, onContinue)
            Pill(if (confirmReset) "Emin misin? Sıfırla" else "Ayarları sıfırla", if (confirmReset) Color(0xFF8A2E2E) else soft, fg) {
                if (confirmReset) onReset() else confirmReset = true
            }
        }
        if (confirmReset) {
            Spacer(Modifier.height(8.dp))
            Text("Listeler, beğeniler, radyo ve podcast abonelikleri silinir. Müzik dosyalarına dokunulmaz.", color = fg.copy(alpha = 0.7f), fontSize = 14.sp)
        }
    }
}

@Composable
private fun Pill(label: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Text(
        label, color = fg, fontSize = 16.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = onClick).padding(horizontal = 18.dp, vertical = 12.dp),
    )
}
