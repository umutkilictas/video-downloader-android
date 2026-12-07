# Katkıda Bulunma Rehberi / Contributing Guide

Projeye katkı sağlamadan önce lütfen aşağıdaki teknik ve hukuki kuralları okuyun.

## Zorunlu Hukuki Sınırlar (Kırmızı Çizgiler)

Aşağıdakilerden herhangi birini içeren Pull Request (PR) veya Issue'lar **kesinlikle reddedilecektir**:

1. **DRM / Teknik Koruma Aşma:** Şifreli akışların şifresini çözme, DRM/EME anahtar çıkarma, ödeme duvarı (paywall) veya oturum/üyelik duvarı aşma, kullanıcı çerezlerini (cookies) otomatik çekme/kaçırma özellikleri.
2. **Telifli Örnek İçerik:** Birim testlerde, örneklerde, README'de veya ekran görüntülerinde telifli video, müzik, film veya sanatçı URL'leri kullanmak. Testlerde yalnızca sahte alan adları/kimlikler (`example.com`, `EXAMPLE12345`) veya Creative Commons / kamuya açık (ör. Blender Foundation) materyaller kullanılmalıdır.
3. **Marka (Trademark) İhlali:** Üçüncü parti şirket veya uygulamaların tescilli logolarını, ikonlarını veya ürün adlarını uygulama kimliği/başlığı olarak eklemek.
4. **Analitik / Reklam / Kapalı Kaynak İkili:** Herhangi bir telemetri SDK'sı, reklam ağı veya GPL-3.0 ile uyumsuz kapalı kaynak bağımlılık eklemek.

## Lisans Koşulu
Bu depoya gönderilen tüm katkılar **GNU General Public License v3.0 (GPL-3.0)** kapsamında lisanslanmış sayılır.

## Geliştirme ve Test Kontrolü
PR göndermeden önce aşağıdaki komutların hatasız geçtiğinden emin olun:

```bash
cd android
./gradlew testDebugUnitTest assembleDebug
```
