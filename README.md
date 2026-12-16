# Konverta

Aplikasi Android untuk mengubah format file langsung di HP, tanpa internet dan tanpa unggah ke mana pun.
Konsepnya meniru [Filee](https://github.com/KnifeLemon/Filee) (MIT): pilih file, lalu ketuk format di **donat** yang muncul.

## Fitur

| Dari | Ke |
|---|---|
| **Video** (MP4, MOV, MKV, WEBM, 3GP, …) | MP3 (192 / 320 / 128 kbps), M4A, MP4 (H.264), MP4 720p, Kompres (720p ±1,5 Mbps), WhatsApp (±15 MB), Bisu (tanpa suara), GIF |
| **Audio** (MP3, M4A, AAC, WAV, FLAC, OGG, OPUS, AMR, …) | MP3 (192 / 320 / 128 kbps), M4A |
| **Foto** (JPG, PNG, WEBP, HEIC, GIF, BMP, AVIF\*) | JPG, PNG, WEBP, HEIC\*\*, Kecilkan (1920 px), PDF (semua foto digabung jadi satu PDF) |
| **PDF** | DOCX (teks bisa diedit; halaman scan jadi gambar), TXT, PNG/JPG per halaman, Gabung (2+ PDF), Pisah per halaman, Kompres |
| **TXT** | PDF (A4), DOCX |
| **DOCX** | PDF atau TXT (teksnya saja, tanpa gambar dan format) |

**OCR (tulisan dari scan/foto)**: PDF → DOCX/TXT otomatis membaca halaman hasil scan dengan Tesseract (offline),
dan foto punya irisan **Teks (OCR)** dan **DOCX (OCR)**. Bahasa: Arab, Indonesia, Inggris; dipilih otomatis dari
halaman pertama. Hasil OCR perlu dicek ulang (harakat, angka, dan simbol seperti ﷺ sering keliru).

**Potong dulu**: untuk satu file video/audio, geser rentang waktu sebelum mengetuk format. Berlaku untuk MP3, M4A, MP4, 720p, Kompres, WhatsApp, Bisu, dan GIF (GIF tanpa potong = 15 detik pertama; dengan potong maks. 30 detik).

\* HEIC/AVIF terbaca di Android 9+ (AVIF di Android 12+).
\*\* Simpan HEIC butuh Android 9+ dan HP yang punya encoder HEVC.

- Buka file lewat tombol **Pilih file**, atau dari Galeri / File Manager / WhatsApp: **Bagikan → Konverta** (bisa banyak file sekaligus).
- Hasil disimpan di **Download/Konverta**, dan bisa langsung dibuka atau dibagikan dari aplikasi.
- Minimal Android 8.0.

## Konverta untuk Windows

Folder `desktop/` berisi versi Windows dengan donat dan fitur yang sama (kecuali simpan ke HEIC). File bisa diseret
ke jendela, dan hasil disimpan **di sebelah file asli**. Video dan audio memakai FFmpeg yang ikut di dalam aplikasi,
jadi tetap jalan tanpa internet.

Unduh dari **[Releases → Latest](https://github.com/musa-cmyk/konverta/releases/latest)**:
- `Konverta-Setup-<nomor>.msi`: installer (tanpa hak admin, ada di menu Start).
- `Konverta-Windows-Portable-<nomor>.zip`: ekstrak, lalu jalankan `Konverta.exe`.

Windows SmartScreen bisa memperingatkan karena installer belum ditandatangani: pilih **More info → Run anyway**.

Build sendiri di Windows: `gradlew :desktop:packageMsi` (taruh `ffmpeg.exe` di `desktop/resources/windows/` dulu),
atau jalankan langsung dengan `gradlew :desktop:run` (memakai FFmpeg dari PATH).

## Cara mendapatkan APK

### Paling mudah

Buka **[Releases → Latest](https://github.com/musa-cmyk/konverta/releases/latest)** dari HP, unduh file `.apk`, lalu pasang.

### Lewat GitHub (build sendiri, tanpa install apa pun di komputer)

1. Buat repository baru di GitHub, lalu unggah seluruh isi folder ini (termasuk folder `.github`).
2. Buka tab **Actions**. Workflow **Build APK** jalan otomatis (±8–12 menit).
3. Setelah selesai (centang hijau), APK muncul di halaman **Releases**. File ZIP-nya juga ada di bagian *Artifacts* run tersebut.
4. Kirim APK ke HP, buka, lalu izinkan *Instal aplikasi tidak dikenal* bila diminta.

### Lewat Android Studio

1. Buka folder ini di Android Studio (Ladybug atau lebih baru).
2. Biarkan Gradle sync selesai. NDK dan CMake akan diunduh otomatis bila belum ada.
3. Pilih **Build → Build App Bundle(s) / APK(s) → Build APK(s)**, atau tekan ▶ dengan HP tersambung lewat USB.

Dari terminal: `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk`.

> APK rilis ditandatangani dengan *debug key* supaya bisa langsung dipasang. Setiap mesin build punya debug key sendiri,
> jadi untuk memperbarui dari APK hasil build mesin lain, aplikasi lama perlu dihapus dulu.
> Untuk Play Store, buat keystore sendiri dan ganti `signingConfig` di `app/build.gradle.kts`.

## Cara kerja

- **MP3**: suara di-*decode* dengan MediaCodec bawaan Android, lalu di-*encode* dengan [LAME](https://lame.sourceforge.io/) 3.99.5
  yang ikut dikompilasi dari `app/src/main/cpp/lame` (Android tidak punya encoder MP3 sendiri).
- **M4A, MP4, 720p, Kompres**: [Media3 Transformer](https://developer.android.com/media/media3/transformer) memakai encoder hardware HP.
- **GIF**: frame diambil dengan MediaMetadataRetriever, lalu ditulis oleh `GifEncoder.java` (palet 256 warna per frame, median cut).
- **Foto**: ImageDecoder / BitmapFactory, HeifWriter untuk HEIC, PdfDocument untuk PDF.
- **PDF → gambar**: PdfRenderer bawaan Android.
- **PDF → DOCX/TXT, gabung, pisah, kompres**: [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) (Apache 2.0); file DOCX ditulis oleh `DocxWriter.java`.
- **DOCX**: teks dibaca dari `word/document.xml` oleh `DocxText.java`.

## Struktur

```
core/                  kode bersama HP + Windows: penyusun teks PDF (Arab), DOCX, GIF
desktop/               Konverta untuk Windows (Compose Desktop, FFmpeg, PDFBox)
app/src/main/
  cpp/                 LAME + pembungkus JNI (mp3enc.c, mp3_jni.c, CMakeLists.txt)
  java/com/musacmyk/konverta/
    MainActivity.kt    pintu masuk, menerima "Bagikan"
    MainViewModel.kt   status dan antrean konversi
    model/Formats.kt   jenis file dan daftar irisan donat
    convert/           semua konverter + penyimpanan ke Download
    ui/                tampilan Compose, donat, tema
.github/workflows/build-apk.yml   build APK otomatis
```

Menambah format: tambahkan entri di `Action` (`model/Formats.kt`), lalu tangani di `Converters.convertOne`.

## Lisensi

- Kode Konverta: MIT.
- PdfBox-Android: Apache License 2.0.
- Tesseract, Tesseract4Android, Tess4J, model tessdata_fast: Apache License 2.0.
- LAME (`app/src/main/cpp/lame`): LGPL 2. Lihat `app/src/main/cpp/lame/COPYING`. LAME dibangun sebagai library terpisah (`libmp3lame.so`).
- Konsep dan desain donat terinspirasi Filee © Myeonggu Kim (KnifeLemon), MIT. Konverta bukan aplikasi resmi Filee.
