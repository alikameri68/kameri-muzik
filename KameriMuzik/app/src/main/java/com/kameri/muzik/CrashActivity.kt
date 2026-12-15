package com.kameri.muzik

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

/**
 * Çökme anında açılan hata ekranı. Kendi sürecinde çalışır ve yalnızca yerleşik
 * Android görünümlerini kullanır; böylece uygulamanın geri kalanı bozuk olsa bile açılır.
 */
class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent.getStringExtra(EXTRA) ?: CrashLog.pending(this) ?: "Kayıt bulunamadı."
        window.statusBarColor = BG
        window.navigationBarColor = BG

        fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()
        fun pill(label: String, gold: Boolean, onClick: () -> Unit) = Button(this).apply {
            this.text = label
            isAllCaps = false
            textSize = 16f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(if (gold) BG else FG)
            background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(if (gold) GOLD else SOFT) }
            setPadding(dp(18), dp(12), dp(18), dp(12))
            setOnClickListener { onClick() }
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(10) }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            setPadding(dp(20), dp(36), dp(20), dp(24))
        }
        root.addView(TextView(this).apply {
            this.text = "Bir sorun oldu"
            textSize = 28f; setTextColor(FG); setTypeface(typeface, Typeface.BOLD)
        })
        root.addView(TextView(this).apply {
            this.text = "Uygulama kapandı. Aşağıdaki sarı düğmeye bas; açılan GitHub sayfasında “Submit new issue”e dokun. Kayıt bana ulaşır, hatayı düzeltirim."
            textSize = 16f; setTextColor(MUTED); setLineSpacing(0f, 1.2f)
            setPadding(0, dp(8), 0, dp(14))
        })
        val log = TextView(this).apply {
            this.text = text
            textSize = 12f; setTextColor(FG); typeface = Typeface.MONOSPACE
            setTextIsSelectable(true)
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        root.addView(ScrollView(this).apply {
            background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(CARD) }
            addView(log)
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f)
        })
        root.addView(pill("GitHub'a gönder", true) {
            runCatching { startActivity(CrashLog.reportIntent(text)) }
                .onFailure { Toast.makeText(this, "Tarayıcı açılamadı", Toast.LENGTH_SHORT).show() }
        })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        fun half(b: Button) = b.apply { layoutParams = LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply { topMargin = dp(10); marginEnd = dp(5); marginStart = dp(5) } }
        row.addView(half(pill("Kopyala", false) {
            (getSystemService(CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("hata", text))
            Toast.makeText(this, "Kopyalandı", Toast.LENGTH_SHORT).show()
        }))
        row.addView(half(pill("Paylaş", false) {
            runCatching { startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)) }
        }))
        root.addView(row)
        root.addView(pill("Uygulamayı yeniden aç", false) {
            CrashLog.clear(this)
            CrashLog.restart(this)
        })
        var confirm = false
        root.addView(pill("Ayarları sıfırla", false) {
            if (!confirm) {
                confirm = true
                Toast.makeText(this, "Listeler, beğeniler ve abonelikler silinir; müzik dosyaları kalır. Onaylamak için bir daha bas.", Toast.LENGTH_LONG).show()
            } else {
                CrashLog.resetAndRestart(this)
            }
        })
        setContentView(root)
    }

    companion object {
        const val EXTRA = "text"
        private val BG = Color.parseColor("#0F1312")
        private val CARD = Color.parseColor("#1A211F")
        private val FG = Color.parseColor("#E6E4DF")
        private val MUTED = Color.parseColor("#B8B5AE")
        private val SOFT = Color.parseColor("#2A3330")
        private val GOLD = Color.parseColor("#E8C547")
    }
}
