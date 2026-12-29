<p align="center"><img src="gambar/banner.webp" width="100%" alt="Konverta on Windows and on an Android phone"></p>

# Konverta

[Bahasa Indonesia](../README.md) · **English**

Convert video, audio, photos, and PDFs, or turn a photo of a document into a clean scan. Everything runs on your device and nothing is uploaded. Free, no ads, open source.

**[Download for Android (APK)](https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta.apk)** · **[Download for Windows (installer)](https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta-Setup.msi)**

The app's interface is currently in Indonesian only. The steps below give the Indonesian button names with their meaning.

Made by **musa-cmyk · Ruang Digital** · [Support development](https://saweria.co/pixeldev) · [License: GPL-3.0-or-later + NOTICE](#license)

## How it works

<p align="center">
  <img src="gambar/hp-1-pilih.webp" width="160" alt="Step 1: home screen with buttons to choose a file or scan with the camera">
  <img src="gambar/hp-2-format.webp" width="160" alt="Step 2: a ring of output formats for a photo">
  <img src="gambar/hp-3-atur.webp" width="160" alt="Step 3: scan settings with filter, paper size, and quality">
  <img src="gambar/hp-4-hasil.webp" width="160" alt="Step 4: the scanned PDF, ready to open or share">
</p>

1. Tap **Pilih file** (choose a file), or share a file to Konverta from another app.
2. Tap a format on the ring. The choices depend on the type of file.
3. For **Scan**, adjust the result, then tap **Simpan PDF** (save as PDF). Other formats start right away.
4. Tap **Buka** (open) or **Bagikan** (share). Files are saved in **Download/Konverta**.

## Features

| From | To |
|---|---|
| **Video** | MP3, M4A, MP4, MP4 720p, compressed, WhatsApp size (about 15 MB), muted video, GIF |
| **Audio** | MP3, M4A |
| **Photo** | JPG, PNG, WEBP, HEIC, smaller size, PDF, document scan, text or DOCX from the writing in the photo |
| **PDF** | DOCX, TXT, one image per page, merge, split, compress |
| **TXT** | PDF, DOCX |
| **DOCX** | PDF or TXT (text only, without images or formatting) |

- **Document scanner:** finds the paper, straightens it, and cleans it up. You can move the corners yourself and save several pages as one PDF.
- **Offline OCR** in Arabic, Indonesian, and English, so scanned PDFs can be searched. Check the result, because diacritics, numbers, and symbols are often misread.
- **Trim** video and audio before converting.
- **Several files at once**, plus light and dark themes.

Windows has the same conversions except saving to HEIC. The scanning camera with automatic shutter is on Android only.

<p align="center">
  <img src="gambar/windows-terang.webp" width="330" alt="Scan settings on Windows, light theme">
  <img src="gambar/windows-gelap.webp" width="330" alt="Video formats on Windows, dark theme">
</p>

## Install

**Android 8 or later:** download the APK, open it, and allow installation from this source. New versions are announced inside the app and install over the old one.

**Windows:** run the installer; no admin rights needed. Windows may show a warning because the installer has no code-signing certificate. If so, choose **More info → Run anyway**. A portable ZIP is available in [Releases](https://github.com/musa-cmyk/konverta/releases/latest).

## Privacy

Your files never leave your device. The app has no accounts, ads, or tracking. It only contacts GitHub to check for announcements and new versions.

## Contributing

Bug reports and ideas are welcome in [Issues](https://github.com/musa-cmyk/konverta/issues), in English or Indonesian. The code is Kotlin with Jetpack Compose (Android) and Compose Multiplatform (Windows). Build steps and the folder layout are in the [Indonesian README](../README.md#untuk-pengembang).

## Support

Konverta is free and every feature is open to everyone. If it helps you, you can support development through [Saweria](https://saweria.co/pixeldev), an Indonesian donation service. A star on this repository also helps other people find the app.

## License

**GPL-3.0-or-later**, see [LICENSE](../LICENSE), with one additional term under section 7(b) in [NOTICE](../NOTICE): every copy or derivative work must keep the attribution **"Dibuat oleh musa-cmyk · Ruang Digital"** and a link to https://github.com/musa-cmyk/konverta on the app's About screen. Converted files are never watermarked. Third-party components are listed in [NOTICE](../NOTICE).

The ring design is inspired by [Filee](https://github.com/KnifeLemon/Filee) © Myeonggu Kim (KnifeLemon), MIT. Konverta is not an official Filee app.
