# Konverta

Aplikasi Android untuk mengubah format file langsung di HP, tanpa internet dan tanpa unggah ke mana pun.
Konsepnya meniru [Filee](https://github.com/KnifeLemon/Filee) (MIT): pilih file, lalu ketuk format di **donat** yang muncul.

## Fitur

| Dari | Ke |
|---|---|
| **Video** (MP4, MOV, MKV, WEBM, 3GP, …) | MP3 (192 / 320 / 128 kbps), M4A, MP4 (H.264), MP4 720p, Kompres (720p ±1,5 Mbps), WhatsApp (±15 MB), Bisu (tanpa suara), GIF |
| **Audio** (MP3, M4A, AAC, WAV, FLAC, OGG, OPUS, AMR, …) | MP3 (192 / 320 / 128 kbps), M4A |
| **Foto** (JPG, PNG, WEBP, HEIC, GIF, BMP, AVIF\*) | JPG, PNG, WEBP, HEIC\*\*, Kecilkan (1920 px), PDF (semua foto digabung jadi satu PDF), **Scan** dokumen (tepi kertas dicari otomatis, diluruskan, bayangan dihapus; PDF atau JPG) |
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

### Scan dokumen

Pilih foto lalu ketuk **Scan**, atau di HP ketuk **📷 Scan kamera**. Layar *Atur scan* menampilkan hasilnya sebelum disimpan:

- **Atur sudut:** geser 4 titik ke sudut kertas (ada kaca pembesar), dan putar kiri/kanan.
- **Filter:** Asli, Warna bersih, Hitam-putih, Abu-abu, ditampilkan berdampingan.
- **Kertas:** ukuran asli, A4, atau F4/Folio (215 × 330 mm). **Kualitas:** kecil, sedang, tinggi.
- **Teks PDF bisa dicari & disalin:** hasil OCR (Arab, Indonesia, Inggris) ditaruh sebagai teks tak terlihat di atas gambar.
- Banyak halaman: tambah, hapus, dan ubah urutan.

**Kamera Konverta (HP)** menyorot tepi kertas langsung dan memotret sendiri saat kertas diam (bisa dimatikan). Butuh izin kamera; foto tidak pernah diunggah.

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

Buka **[Releases → Latest](https://github.com/musa-cmyk/konverta/releases/latest)** dari HP, unduh file `.apk`, lalu pasang. Setelah terpasang, versi baru diberitahukan lewat ikon lonceng di aplikasi.

Versi baru bisa langsung dipasang di atas versi lama (tanpa uninstall), karena setiap rilis ditandatangani dengan kunci yang sama. Pengecualian: versi 1.1.23 ke bawah masih memakai kunci acak, jadi pindah dari versi itu perlu uninstall sekali.

> Untuk fork/build sendiri: isi secret `KONVERTA_KEYSTORE_BASE64` (file .p12 dalam base64) dan `KONVERTA_KEYSTORE_PASSWORD` di Settings → Secrets → Actions. Tanpa itu, APK memakai kunci debug dan hanya bisa dipasang baru.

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

## Dukung Proyek Ini

Konverta gratis, tanpa iklan, dan semua fiturnya terbuka untuk semua orang. Kalau aplikasi ini membantu, kamu bisa mentraktir kopi pengembangnya:

- **Saweria:** https://saweria.co/pixeldev (bisa QRIS, e-wallet, transfer)
- Di aplikasi: **☕ Dukung Pengembang** di bagian bawah layar utama (Windows: menu **Bantuan**).

Donasi tidak membuka fitur apa pun; tidak berdonasi pun semuanya tetap jalan. Aplikasi hanya bertanya sekali, setelah 10 konversi berhasil, dan bisa dimatikan dengan "Jangan tampilkan lagi".

## Bagikan aplikasi

Ikon bagikan ada di sebelah lonceng (Windows: juga di menu **Bantuan**).

- **Kirim aplikasinya (.apk)** (HP): mengirim APK yang sedang terpasang lewat Quick Share, Bluetooth, WhatsApp, dan lain-lain. Isinya sama persis, jadi teman bisa menerima update seperti biasa. Salinannya dihapus otomatis setelah sehari.
- **Kirim link unduhan**: link yang selalu mengunduh versi terbaru.
  - Android: https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta.apk
  - Windows: https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta-Setup.msi

Login, file, dan pengaturan pengguna tidak ikut terkirim. Setiap rilis menyertakan salinan bernama tetap itu; fitur update tetap memakai berkas yang bernomor versi.

## Notifikasi & pengumuman (`meta/info.json`)

Lonceng di pojok kanan atas aplikasi membaca dua alamat, paling sering sekali tiap 6 jam (atau saat **Periksa sekarang** ditekan):

1. `https://raw.githubusercontent.com/musa-cmyk/konverta/main/meta/info.json` untuk pengumuman,
2. rilis terbaru di GitHub Releases, untuk pemberitahuan **Update tersedia**.

Tidak ada pelacakan atau data yang dikirim. Kalau sedang offline, aplikasi diam saja dan memakai salinan terakhir.

Cara menulis pengumuman: edit `meta/info.json` di branch `main`, lalu commit. Contoh:

```json
{
  "schema": 1,
  "announcements": [
    {
      "id": "2027-01-05-fitur-baru",
      "type": "info",
      "title": "Fitur baru: kompres PDF",
      "body": "Sekarang PDF bisa dikecilkan langsung dari menu PDF.",
      "url": "https://github.com/musa-cmyk/konverta/releases/latest",
      "date": "2027-01-05",
      "pinned": false,
      "minVersion": "1.1.0",
      "maxVersion": ""
    }
  ],
  "donation": {
    "saweria": "https://saweria.co/pixeldev",
    "trakteer": "",
    "github": "",
    "message": "Aplikasi ini gratis, tanpa iklan, dan open source. Kalau terbantu, traktir kopi pengembangnya 🙏"
  }
}
```

- `id` harus unik dan jangan diubah setelah terbit (dipakai untuk status "sudah dibaca"). Format tanggal di depan memudahkan.
- `type`: `info` (biasa), `update`, atau `penting` (muncul sekali sebagai dialog saat aplikasi dibuka).
- `pinned: true` menaruhnya paling atas.
- `minVersion` / `maxVersion` (boleh kosong) membatasi versi aplikasi yang melihatnya, misalnya peringatan khusus pengguna versi lama.
- `url` (boleh kosong) memunculkan tombol **Buka**.
- `trakteer` / `github` yang diisi memunculkan tombol tambahannya di layar donasi.

Pemberitahuan update muncul otomatis saat ada rilis baru bertag `vX.Y.Z` yang lebih tinggi dari versi terpasang. Isi catatan rilis menjadi changelog-nya, dan tombolnya langsung mengunduh `.apk` (HP) atau `.msi` (Windows). Update tidak pernah dipaksa.

## Lisensi

Sejak versi 1.1, Konverta dirilis di bawah **GNU General Public License v3.0 or later (GPL-3.0-or-later)**. Lihat [`LICENSE`](LICENSE).

Ada satu ketentuan tambahan menurut GPL-3.0 pasal 7(b), tertulis di [`NOTICE`](NOTICE): setiap salinan atau turunan wajib tetap menampilkan atribusi **"Dibuat oleh musa-cmyk · Ruang Digital"** beserta tautan ke https://github.com/musa-cmyk/konverta di layar **Tentang** aplikasi. Atribusi ini hanya tampil di aplikasi; file hasil konversi tidak pernah diberi watermark.

Rilis sebelumnya (tag `build-1` sampai `build-15`) tetap berlisensi MIT seperti saat dirilis. Perubahan lisensi hanya berlaku untuk versi 1.1 ke atas.

Komponen pihak ketiga (semuanya kompatibel dengan GPL-3.0, rincian di `NOTICE`):

- LAME (`app/src/main/cpp/lame`): LGPL 2. Lihat `app/src/main/cpp/lame/COPYING`. LAME dibangun sebagai library terpisah (`libmp3lame.so`).
- FFmpeg (versi Windows): build GPL dari [BtbN/FFmpeg-Builds](https://github.com/BtbN/FFmpeg-Builds), dijalankan sebagai program terpisah. Kode sumber: https://github.com/FFmpeg/FFmpeg.
- PdfBox-Android, Apache PDFBox, Tesseract, Tesseract4Android, Tess4J, model tessdata_fast, AndroidX, Compose, Media3: Apache License 2.0.
- TwelveMonkeys ImageIO: BSD-3-Clause.
- Konsep dan desain donat terinspirasi Filee © Myeonggu Kim (KnifeLemon), MIT. Konverta bukan aplikasi resmi Filee.
