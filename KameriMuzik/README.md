# Kamerî Müzik

Kamerî Kitaplık'ın tasarım dilini taşıyan, tamamen native bir müzik ve video oynatıcı.
WebView yok: arayüz Jetpack Compose, oynatma Media3 (ExoPlayer) ile yazıldı.

## Ne var

- Cihazdaki müzik ve videoları tarar (Müzik, Video, Beğeniler sekmeleri, arama)
- Arka planda çalma, bildirim ve kilit ekranı kontrolleri, kulaklık tuşları
- Kulaklık çıkınca duraklatma, başka uygulama ses alınca ses odağı yönetimi
- Mini oynatıcıdan tam ekrana parmağı takip eden, kesintisiz geçiş
- Kapaktan alınıp uygulama paletine çekilen ortam ışığı
- Dokunsal geri bildirimli ilerleme çubuğu
- Video: çift dokunuşla 10 saniye sarma, tam ekran, küçük pencere (PiP),
  görüntüyü kapatıp yalnız sesle devam etme
- Karıştırma ve tekrar modları, beğeniler
- Gece (varsayılan), Siyah ve Krem temaları

### 1.1 ile gelenler

- **Çalma listeleri**: oluştur, yeniden adlandır, sil; çoklu seçimle parça ekle,
  sırasını değiştir, kapaklardan mozaik liste görseli, liste ekranında kapaktan ışık
- **Akıllı listeler**: Son eklenenler, En çok dinlenenler, Beğeniler
- **Otomatik tarama**: cihaza müzik ya da video eklenince kitaplık kendiliğinden
  güncellenir, uygulamaya dönüşte sessizce yeniden taranır, aşağı çekip yenileme,
  "3 yeni parça bulundu" bildirimi, isteğe bağlı kısa sesleri (sesli notlar) gizleme
- **Uyku zamanlayıcısı**: 5–90 dakika ya da "parça bitince"; sonunda ses yavaşça kısılır
- **Çalma hızı** 0,5×–2× (perde korunur)
- **Sıradakiler**: sırayı gör, atla, çıkar, liste olarak kaydet;
  "Sıradaki olarak çal" ve "Sıranın sonuna ekle"
- **Kaldığın yerden devam**: uygulama yeniden açılınca son sıra ve konum hazır bekler
- Kitaplıkta sıralama (A–Z, sanatçı, yeni eklenen), Karıştır / Hepsini çal,
  uzun basınca parça seçenekleri, Ayarlar paneli

## APK nasıl alınır (bilgisayarsız)

Depoya her gönderimde **Actions** sekmesindeki "APK" iş akışı çalışır ve imzalı bir
release APK üretir:

- `main` dalında: **Releases** sayfasına `v1.1.N` adıyla yeni bir sürüm eklenir;
  APK'yı telefondan doğrudan oradan indirip kurabilirsin.
- Diğer dallarda: iş akışı sayfasının altındaki **Artifacts** bölümünden indirilir.

Sürüm numarası her derlemede kendiliğinden artar.

### Sabit imza anahtarı (bir kez yapılır)

Her APK aynı anahtarla imzalanırsa yeni sürüm eskisini silmeden, güncelleme olarak
kurulur ve beğenilerin, listelerin kaybolmaz. Depo herkese açık olduğundan anahtar
depoya konmaz; GitHub sırrı olarak eklenir:

1. Depoda **Settings → Secrets and variables → Actions → New repository secret**.
2. Adı `KAMERI_KEYSTORE_BASE64`, değeri anahtar dosyasının base64 metni.
3. Kendi anahtarını kullanacaksan şifreleri de `KAMERI_KEYSTORE_PASSWORD`,
   `KAMERI_KEY_ALIAS`, `KAMERI_KEY_PASSWORD` sırlarına yaz.

Sır yoksa APK yine derlenir ama her seferinde farklı bir hata ayıklama anahtarıyla
imzalanır; o durumda yeni APK'yı kurmadan önce eskisini kaldırman gerekir.

## Yapı

```
app/src/main/java/com/kameri/muzik/
  App.kt                 Görsel yükleyici (video karesi desteğiyle)
  MainActivity.kt        Tek ekran, küçük pencere geçişi
  MainViewModel.kt       Kitaplık, listeler, beğeniler, uyku zamanlayıcısı, tema
  data/                  MediaStore taraması ve gözlemcisi, listeler, tercih kaydı
  playback/              Arka plan oynatma servisi
  player/                Arayüzün servise bağlantısı
  ui/                    Kitaplık, listeler, oynatıcı, paneller, tam ekran video
  ui/theme/              Renkler, yazı tipleri, hareket eğrileri
```

## Yazı tipleri

Literata ve Plus Jakarta Sans, SIL Open Font License 1.1 ile dağıtılır
(`licenses/` klasörüne bakın).
