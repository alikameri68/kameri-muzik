# Kamerî Müzik 2.5

1.1.x'in yerel (otomatik tarama, arka planda çalma, küçük pencerede video) özellikleriyle
2.x arayüzünün bütün özellikleri tek uygulamada.

- **Kitaplık**: telefondaki müzik ve videolar kendiliğinden gelir; yeni indirilenler anında eklenir
- **Sözler**: satır satır akan sözler, çift dokunuşla zamanlama, basılı tutunca satır tekrarı, söz kartı
- **Karaoke**: vokal kısma ve satırın altınla dolması
- **Ses**: ekolayzır, ses düzeyi eşitleme, şarkılar arası geçiş, yumuşak duraklatma, gece sesi
- **Yapay zekâ** (kendi Gemini anahtarınla): liste kurma, sanatçı düzeltme, sözleri yazıya dökme
- **Radyo**: radio-browser.info'dan arama, adresle ekleme
- **Podcast**: abone olma, arama, yeni bölüm haberi, kaldığın yerden devam
- **Ezan vaktinde** kısma ya da duraklatma (81 il, yaklaşık hesap)
- **Listeler**: akıllı listeler, kodla paylaşma, yinelenenleri bulma
- Bildirim, kilit ekranı, ana ekran widget'ı, küçük pencerede video (PiP)
- Türkçe ve İngilizce arayüz, yedekle / geri yükle

## Yapı

- `app/src/main/java/...`: Kotlin kabuğu (WebView, MediaStore taraması, medya bildirimi, widget)
- `app/src/main/assets/www/index.html`: arayüz (tek dosya)

## APK

`main` dalına her gönderimde Actions sayfasındaki "APK" iş akışı çalışır ve Releases'e
`v2.4.N` adıyla yeni sürüm ekler. Her sürümün eskisinin üstüne kurulabilmesi için depo
sırlarına `KAMERI_KEYSTORE_BASE64`, `KAMERI_KEYSTORE_PASSWORD`, `KAMERI_KEY_ALIAS`,
`KAMERI_KEY_PASSWORD` eklenmeli.
