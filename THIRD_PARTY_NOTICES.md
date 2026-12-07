# Üçüncü Parti Açık Kaynak Bildirimleri / Third-Party Notices

Bu proje aşağıdaki açık kaynak bileşenleri kullanmaktadır. Dağıtılan APK paketleri GPL-3.0 kapsamındaki ikili bileşenleri (`libffmpeg.so`, `Python`, `yt-dlp`) içerdiğinden, **GPL-3.0 Madde 6 ("Corresponding Source")** gereğince ilgili tüm kaynak kod depoları ve sürüm etiketleri aşağıda belirtilmiştir.

---

## 1. GPL-3.0 Bileşenler ve Karşılık Gelen Kaynak Kodlar (Corresponding Source)

| Bileşen | Sürüm / Yapı | Lisans | Kaynak Kod Deposu |
| :--- | :--- | :--- | :--- |
| **youtubedl-android** (`library` & `ffmpeg`) | `0.18.1` (`io.github.junkfood02.youtubedl-android`) | GPL-3.0 | https://github.com/JunkFood02/youtubedl-android/releases/tag/v0.18.1 (upstream: https://github.com/yausername/youtubedl-android) |
| **FFmpeg** (gömülü `libffmpeg.so`) | `youtubedl-android v0.18.1` içinde derlenmiş | GPL-3.0 | https://ffmpeg.org/download.html & derleme betikleri: https://github.com/JunkFood02/youtubedl-android |
| **x264 (`libx264`)** (FFmpeg içinde H.264 kodlayıcı) | `youtubedl-android v0.18.1` içinde derlenmiş | GPL-2.0+ / GPL-3.0 uyumlu | https://www.videolan.org/developers/x264.html |

> **GPL-3.0 Madde 6 Bildirimi:** Release APK paketlerinde bulunan önceden derlenmiş yerel ikili dosyalar (`libffmpeg.so`, gömülü Python çalışma zamanı ve destek kitaplıkları) doğrudan `io.github.junkfood02.youtubedl-android:library:0.18.1` ve `:ffmpeg:0.18.1` paketlerinden alınmaktadır. Tam karşılık gelen kaynak kod ve derleme reçeteleri yukarıdaki `v0.18.1` etiketi altında yer almaktadır.

---

## 2. Diğer Açık Kaynak Bağımlılıkları

| Bileşen | Sürüm | Lisans | Kaynak / Lisans Bağlantısı |
| :--- | :--- | :--- | :--- |
| **yt-dlp** | Uygulama içi güncellenebilir | The Unlicense | https://github.com/yt-dlp/yt-dlp |
| **libwebp** (FFmpeg WebP kodlayıcı) | `youtubedl-android v0.18.1` içinde derlenmiş | BSD-3-Clause | https://chromium.googlesource.com/webm/libwebp |
| **AndroidX Core KTX** (`androidx.core:core-ktx`) | `1.13.1` | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| **AndroidX AppCompat** (`androidx.appcompat:appcompat`) | `1.7.0` | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| **AndroidX Activity KTX** (`androidx.activity:activity-ktx`) | `1.9.3` | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| **AndroidX Lifecycle Runtime KTX** (`androidx.lifecycle:lifecycle-runtime-ktx`) | `2.8.7` | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| **AndroidX RecyclerView** (`androidx.recyclerview:recyclerview`) | `1.3.2` | Apache-2.0 | https://developer.android.com/jetpack/androidx |
| **Material Components for Android** (`com.google.android.material:material`) | `1.12.0` | Apache-2.0 | https://github.com/material-components/material-components-android |
| **Kotlinx Coroutines Android** (`org.jetbrains.kotlinx:kotlinx-coroutines-android`) | `1.9.0` | Apache-2.0 | https://github.com/Kotlin/kotlinx.coroutines |

Apache License 2.0 metni: https://www.apache.org/licenses/LICENSE-2.0

---

## 3. Yalnızca Test Bağımlılıkları (Dağıtılan APK'ya Dahil Edilmez)

| Bileşen | Sürüm | Lisans |
| :--- | :--- | :--- |
| **JUnit 4** (`junit:junit`) | `4.13.2` | EPL-1.0 |
| **JSON in Java** (`org.json:json`) | `20240303` | Public Domain (JSON License) |
