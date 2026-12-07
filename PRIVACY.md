# Gizlilik Politikası / Privacy Policy

## Türkçe

**Video İndirici**, gizlilik öncelikli ve sunucusuz bir açık kaynak Android uygulamasıdır.

- **Kişisel Veri Toplanmaz:** Uygulama hiçbir kullanıcı hesabı, kimlik bilgisi, konum verisi, cihaz tanımlayıcısı, analitik veya telemetri verisi toplamaz, saklamaz ya da üçüncü taraflarla paylaşmaz.
- **Reklam ve İzleme Yoktur:** Uygulama içinde herhangi bir reklam SDK'sı, çökme raporlayıcı veya izleme kütüphanesi bulunmaz.
- **Geliştirici Sunucusu Yoktur:** Uygulamaya ait hiçbir aracı sunucu yoktur. Tüm video analiz, indirme ve dönüştürme işlemleri doğrudan kullanıcının cihazında çalışır.
- **Ağ İstekleri:**
  - İndirme işlemi sırasında uygulama yalnızca kullanıcının kendi girdiği veya paylaştığı medya bağlantısına doğrudan bağlanır.
  - Kullanıcı "Motoru Güncelle" düğmesine bastığında (veya ilk meta veri hatasında otomatik tek seferlik güncelleme tetiklendiğinde), resmi `yt-dlp` GitHub Releases sürüm bilgisi/paketi indirilir.
  - **Sticker Stüdyosu** sekmesi %100 çevrimdışı çalışır ve hiçbir ağ bağlantısı kurmaz.
- **Yerel Depolama ve Güvenlik:**
  - İndirme geçmişi ve sticker paket listesi yalnızca cihaz içindeki uygulama özel alanında (`SharedPreferences`) tutulur.
  - Kaydedilen medya dosyaları standart Android `MediaStore` üzerinden cihaz galerisine (`DCIM/` veya `Music/`) yazılır.
  - `android:allowBackup="false"` ayarı ile uygulama verilerinin otomatik bulut yedeğine alınması kapatılmıştır ve şifresiz HTTP trafiği (`usesCleartextTraffic`) varsayılan olarak devre dışıdır.

---

## English

**Video İndirici** is a privacy-first, serverless, open-source Android application.

- **Zero Data Collection:** The app does not collect, store, transmit, or sell any personal data, device identifiers, analytics, crash logs, or telemetry.
- **No Ads or Trackers:** There are no advertising SDKs or third-party tracking libraries.
- **No Developer Backend:** All media parsing, downloading, and transcoding run locally on the user's device.
- **Network Connections:**
  - Network requests are sent only to the media URL explicitly provided by the user, and to official `yt-dlp` GitHub Releases when updating the local engine.
  - The **Sticker Studio** works 100% offline.
- **Local Storage Hardening:** Download history and sticker metadata remain strictly on-device (`SharedPreferences` and user `MediaStore` gallery), with `android:allowBackup="false"` and cleartext traffic disabled by default.
