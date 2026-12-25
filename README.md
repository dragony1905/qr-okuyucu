<div align="center">

<img src="docs/banner.svg" alt="QR Okuyucu" width="100%"/>

<br/>

**QR kod ve barkodları oku, oluştur, sakla.**
Kamerayı koda tut; link, Wi-Fi, kişi ya da konum, ne ise ona göre akıllı bir sonuç gör.
İnternet izni yok: her şey telefonunda olur.

<br/>

<a href="https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk">
  <img src="docs/download.svg" alt="APK indir · Android 8+ / Download APK" width="420"/>
</a>

<br/>

<sub>Doğrudan link: <a href="https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk">https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk</a></sub>

<br/><br/>

![Android](https://img.shields.io/badge/Android-8.0%2B-2563EB?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9-0EA5E9?style=for-the-badge&logo=kotlin&logoColor=white)
![İnternet](https://img.shields.io/badge/internet%20izni-yok-06B6D4?style=for-the-badge)
![Reklam](https://img.shields.io/badge/reklam-yok-22C55E?style=for-the-badge)

</div>

---

## 📲 Kurulum

1. Yukarıdaki **APK indir** butonuna dokun (ya da doğrudan linki aç).
2. İndirilen `QrOkuyucu.apk` dosyasını aç.
3. Telefon sorarsa tarayıcıya ya da dosya yöneticisine **bilinmeyen uygulamaları yükleme** izni ver
   (Ayarlar → Uygulamalar → Özel erişim → *Bilinmeyen uygulamaları yükle*).
4. **Yükle**'ye dokun, sonra uygulamayı aç. **Android 8.0 ve üstü** gerekir.

> Güncellemek için yeni APK'yı aynı şekilde kurman yeterli; geçmişin ve ayarların kalır.

---

<img src="docs/features.svg" alt="Özellikler" width="100%"/>

## ✨ Özellikler

| | |
|---|---|
| 🔍 **Her kodu okur** | **QR**, **Data Matrix**, **Aztec**, **PDF417**, **EAN-13 / EAN-8**, **UPC-A / UPC-E**, **Code 128 / 39 / 93**, **Codabar** ve **ITF**. |
| 📷 **Akıllı kamera** | **Fener**, **yakınlaştırma**, **dokunarak odaklama**, **ön / arka kamera**. İstersen Tara sekmesinde kamera kendiliğinden açılır. |
| 🖼️ **Galeriden ve Paylaş'tan** | Fotoğraftaki ya da ekran görüntüsündeki kodu oku. Başka bir uygulamada resmi **Paylaş → QR Okuyucu ile oku** diye gönder, kod hemen çözülsün. |
| 🧠 **Akıllı sonuçlar** | **Link**, **Wi-Fi** (bağlan), **kişi**, **telefon**, **e-posta**, **SMS**, **konum**, **etkinlik** ve **ürün** barkodları için türüne uygun butonlar. |
| 🛡️ **Güvenli linkler** | Link **asla kendiliğinden açılmaz**: sonuçta önce link gösterilir, yanında **güvenlik ipuçları** olur; açıp açmamaya sen karar verirsin. |
| ✏️ **QR ve barkod oluştur** | **Metin, link, Wi-Fi, kişi, telefon, e-posta, SMS, konum** için QR; ayrıca **Code 128** ve **EAN-13** barkod. **Renkler** ve **hata düzeltme seviyesi** seçilebilir. |
| 📤 **Paylaş ve kaydet** | Kodu resim olarak **paylaş** ya da **galeriye kaydet**. |
| 🕘 **Geçmiş** | **Arama**, tür **filtreleri**, **favoriler**, **yeniden adlandırma** ve **CSV dışa aktarma**. İstersen geçmiş kaydını kapat. |
| 🎨 **Liquid Glass tasarım** | Cam kartlar, yumuşak animasyonlar, Inter yazı tipi. **Sistem, açık, koyu, düz siyah, düz beyaz** temalar + **renk seçenekleri**. |
| 🌍 **Dil** | **Türkçe** ve **English** (ya da telefonun dili). |
| ⚙️ **Ayarlar** | Titreşim, bip sesi, otomatik kopyalama, link güvenlik uyarıları, kamera izni durumu, geçmişi temizleme. |

## 🔒 Gizlilik

- Uygulamada **internet izni hiç yok**: hiçbir veri dışarı gönderilemez.
- Kodlar **telefonda okunur ve oluşturulur**; **kamera yalnızca tarama sırasında** kullanılır.
- Hesap yok, reklam yok, takip yok. Geçmiş ve ayarlar **yalnızca telefonunda** kalır.

## 🛠️ Teknik

**Kotlin** · **Android Views** · Material 1.12 · **CameraX** (önizleme ve kare analizi, Google Play hizmetleri gerekmez) ·
**ZXing core** (okuma ve oluşturma, Apache 2.0) · **Inter** yazı tipi (SIL OFL 1.1) · minSdk 26 (Android 8.0+).

## 🏗️ Derleme

Her `main` push'unda **GitHub Actions** APK'yı derler ve **Releases** bölümündeki `son-surum` sürümüne
`QrOkuyucu.apk` olarak yayınlar. Yukarıdaki indirme linki her zaman en son sürümü verir.

Yerelde derlemek için Android SDK ve JDK 17 ile:

```
gradle assembleDebug
```

## 📄 Lisanslar

- [ZXing](https://github.com/zxing/zxing): Apache License 2.0.
- [Inter](https://rsms.me/inter/) yazı tipi: SIL Open Font License 1.1, bkz. [`docs/INTER-LICENSE.txt`](docs/INTER-LICENSE.txt).

---

## 🇬🇧 English

**QR Okuyucu** (QR Scanner) reads, creates and keeps QR codes and barcodes, entirely on your phone.

[**⬇️ Download the APK**](https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk)
· `https://github.com/dragony1905/qr-okuyucu/releases/latest/download/QrOkuyucu.apk`

**Install:** open the downloaded `QrOkuyucu.apk`; if your phone asks, allow your browser or file manager to
**install unknown apps**, then tap **Install**. Requires **Android 8.0+**.

**Features**

- **Reads everything:** QR, Data Matrix, Aztec, PDF417, EAN-13/8, UPC-A/E, Code 128/39/93, Codabar and ITF.
- **Camera:** torch, zoom, tap to focus, front/back camera; optionally starts by itself on the Scan tab.
- **From the gallery and from Share:** read a code in a photo or screenshot, or share an image from any app to
  *Scan with QR Scanner*.
- **Smart results:** links, Wi-Fi (connect), contacts, phone, email, SMS, location, events and product barcodes,
  each with fitting actions.
- **Safe links:** links are **never opened automatically**. The link is shown first, with safety hints, and you
  decide whether to open it.
- **Create:** QR codes for text, link, Wi-Fi, contact, phone, email, SMS and location, plus Code 128 and EAN-13
  barcodes, with custom colors and error-correction level. **Share** them or **save to the gallery**.
- **History:** search, filters, favorites, rename and CSV export (or turn history saving off).
- **Liquid Glass design:** System / Light / Dark / Pure black / Pure white themes + accent colors. Turkish / English.

**Privacy:** the app has **no internet permission at all**. Codes are read and created on the device, and the camera
is used only while scanning. No account, no ads, no tracking.

**Tech:** Kotlin · Android Views · CameraX · ZXing core (Apache 2.0) · Inter font (SIL OFL 1.1) · minSdk 26.
GitHub Actions builds the APK on every push to `main` and publishes it to the `son-surum` release, so the download
link above always gives the newest version.
