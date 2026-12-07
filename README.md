# Video İndirici & Sticker Stüdyosu (Android)

Herkese açık ve izin verilen medya bağlantılarından **Paylaş** menüsü, **Hızlı Ayarlar Karesi** veya bağlantı yapıştırarak kalite/format seçimiyle doğrudan telefonun **Galerisine** kayıt yapabilen; ayrıca cihazdaki videolardan **sesli MP4 klipleri** ve **hareketli WebP sticker paketleri** üreten sunucusuz, açık kaynak ve reklamsız bir `yt-dlp` Android arayüzüdür.

---

## İndirme & Kurulum (Son Kullanıcılar İçin)

👉 **[En Güncel Sürümü İndir (GitHub Releases)](https://github.com/umutkilictas/video-downloader-android/releases/latest)** · [Tüm Sürümler](https://github.com/umutkilictas/video-downloader-android/releases)

1. Yukarıdaki bağlantıdan en güncel sürümün altındaki **Assets** (Varlıklar) bölümünü açın.
2. Cihazınıza uygun dosyayı indirin:

| Dosya Adı | Hangi Cihazlar İçin? |
| :--- | :--- |
| **`VideoIndirici-vX.Y.Z-arm64-v8a.apk`** | **Android telefon ve tabletler (Önerilen)** — Günümüzdeki tüm modern Android cihazlar |
| `VideoIndirici-vX.Y.Z-x86_64.apk` | **PC emülatörleri** — Android Studio Emülatörü, x86_64 tabanlı Chromebook vb. |
| `SHA256SUMS.txt` | *(İsteğe bağlı)* İndirilen APK dosyasının bütünlüğünü doğrulama dosyası |

3. İndirilen `.apk` dosyasına dokunun. Android'in standart **"Bilinmeyen kaynaklardan uygulama yükleme"** iznini onaylayıp **Yükle** deyin. *(Uygulama Google Play yerine doğrudan GitHub Releases üzerinden açık kaynak olarak dağıtıldığı için bu uyarı normaldir; tüm sürümler GitHub Actions ile doğrudan bu kaynak koddan şeffaf biçimde derlenir.)*
4. İlk açılışta **Bildirim İzni**'ni onaylayın (arka plan indirme ilerleme çubuğu için gereklidir).
5. **Motor & Uygulama Güncelleme:** Sağ üstteki yenileme simgesi cihaz içi `yt-dlp` motorunu günceller; yeni bir uygulama sürümü çıktığında Releases sayfasından yeni APK'yı indirip mevcut kurulumun üzerine yükleyebilirsiniz.

<details>
<summary>İsteğe bağlı: SHA-256 doğrulaması</summary>

Aynı sürümde paylaşılan `SHA256SUMS.txt` dosyası ile indirdiğiniz APK'nın değişmediğini doğrulayabilirsiniz:

```bash
sha256sum -c SHA256SUMS.txt --ignore-missing
```

</details>

---

## Nasıl Kullanılır?
- **Paylaş Menüsü:** Herhangi bir uygulamada **Paylaş → Video İndir** seçin, kaliteyi belirleyip **İndir ve Galeriye Kaydet**'e dokunun.
- **Hızlı Ayarlar Karesi:** Bildirim panelini iki kez aşağı çekip **Düzenle** menüsünden **Video İndir** karesini ekleyin; bağlantı kopyaladıktan sonra bu kareye basarak doğrudan indirme penceresini açın.
- **Sticker Stüdyosu:** Üst çubuktan **Sticker Stüdyosu** sekmesine geçip galeriden veya indirilenlerden video seçerek `0.5–10 sn` klip veya hareketli WebP paketi oluşturun.

### Galeri Klasörleri
- Videolar: **`DCIM/VideoIndirici`**
- Sesli sticker klipleri: **`DCIM/WhatsAppStickers`**
- Ses dosyaları (`MP3` / `M4A`): **`Music/VideoIndirici`**

---

## Özellikler
- **Sunucusuz Yerel Motor (`android/`):** `youtubedl-android` (`yt-dlp` + `FFmpeg`) motorunu tamamen cihaz içinde çalıştırır; harici sunucu veya üyelik gerektirmez.
- **Paylaş Menüsü & Hızlı Ayarlar Karesi:** Desteklenen herkese açık medya sayfalarından tek dokunuşla kalite seçimi (En Yüksek MP4, 1080p, 720p, 480p, 360p, MP3, M4A).
- **Çevrimdışı Sticker Stüdyosu:**
  - **Galeri** veya **İndirilenler** listesinden video seçimi.
  - `0.5–10 sn` canlı kırpma önizlemesi, **1:1 Kare Kırp** veya **Kareye Sığdır** kadraj seçenekleri.
  - **Sesli Video Sticker Klibi (MP4):** Orijinal sesi koruyarak `DCIM/WhatsAppStickers` albümüne kaydeder.
  - **Sessiz Hareketli Paket (WebP ≤500 KB):** Otomatik boyut optimizasyonu ile animasyonlu WebP üretir ve WhatsApp'ın resmi 3. parti sticker `ContentProvider` protokolü (`ENABLE_STICKER_PACK`) ile uyumlu paketler (3–30 sticker) oluşturur.
- **Galeri Yönetimi:** Kayıtlı medya ve sticker kliplerini doğrudan galeriden silme ve telefon galerisinden haricen silinen dosyaları listeden otomatik temizleme.
- **Responsive & Day/Night Tasarım:** Farklı ekran boyutları, yatay görünüm ve otomatik Açık / Koyu tema desteği.

---

## Gizlilik & Güvenlik Mimarisi
- **Sıfır İzleme / Sıfır Reklam:** Analitik, reklam SDK'sı, telemetri veya geliştirici tarafından işletilen aracı sunucu bulunmaz.
- **Doğrudan Bağlantı:** Uygulama yalnızca kullanıcının sağladığı medya adresine (ve motor güncellemesi istendiğinde resmi `yt-dlp` GitHub sürümüne) bağlanır; Sticker Stüdyosu %100 çevrimdışı çalışır.
- **Sertleştirilmiş Manifest:** `android:allowBackup="false"` ve varsayılan HTTPS zorunluluğu (`usesCleartextTraffic` kapalı) ile yapılandırılmıştır.

Ayrıntılar için [PRIVACY.md](PRIVACY.md) dosyasına bakın.

---

## Kaynaktan Derleme (Geliştiriciler İçin)
- Gereksinimler: **JDK 17+** (CI'da JDK 21) ve **Android SDK** (`android/local.properties` içinde `sdk.dir` tanımlı olmalı).
```bash
cd android
./gradlew testDebugUnitTest
./gradlew assembleDebug
```
Üretilen debug APK dosyaları `android/app/build/outputs/apk/debug/` altında yer alır. İmzalı release derlemesi için `RELEASE_STORE_FILE`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_ALIAS` ve `RELEASE_KEY_PASSWORD` ortam değişkenlerini tanımlayarak `./gradlew assembleRelease` çalıştırabilirsiniz.

---

## Lisans & Üçüncü Parti Bildirimleri
- Bu proje, gömülü `youtubedl-android` (`yt-dlp` + `libx264` destekli `FFmpeg`) bileşenleriyle uyumlu olarak **GNU General Public License v3.0 (GPL-3.0)** altında lisanslanmıştır. Ayrıntılar için [LICENSE](LICENSE) dosyasına bakın.
- Üçüncü parti kütüphanelerin lisansları ve GPL-3.0 karşılık gelen kaynak kod (Corresponding Source) bağlantıları için [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md) dosyasını inceleyin.
- Katkı kuralları için [CONTRIBUTING.md](CONTRIBUTING.md), güvenlik bildirimleri için [SECURITY.md](SECURITY.md) dosyalarına bakın.

---

## Yasal Uyarı / Legal Disclaimer

**Türkçe:**
- Bu yazılım yalnızca **kişisel kullanım ve içerik sahiplerinin izin verdiği / herkese açık materyaller** için geliştirilmiştir. DRM (Dijital Hak Yönetimi) veya teknik koruma önlemlerini aşma, şifre çözme ya da ücretli/üyelikli içerik duvarlarını atlatma özelliği içermez.
- İndirilen veya dönüştürülen medyaların telif haklarına ve ilgili üçüncü parti platformların hizmet koşullarına uymak tamamen kullanıcının sorumluluğundadır.
- Bu yazılım GPL-3.0 kapsamında **"OLDUĞU GİBİ" (AS IS)** ve hiçbir garanti olmaksızın sunulur.
- Bu projenin **WhatsApp, Meta veya herhangi bir üçüncü parti medya platformuyla** resmi bir bağlantısı, ortaklığı veya onayı yoktur.

**English:**
- This software is intended solely for **personal use and publicly accessible or properly authorized media**. It does not circumvent DRM or technological protection measures, decrypt protected streams, or bypass paywalls/authentication gates.
- Users are solely responsible for complying with applicable copyright laws and third-party platform terms of service.
- This software is provided **"AS IS"**, without warranty of any kind, under the terms of GPL-3.0.
- This project is **not affiliated with, endorsed by, or sponsored by WhatsApp, Meta, or any third-party media platform**.
