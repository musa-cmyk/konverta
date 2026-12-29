<p align="center"><img src="docs/gambar/banner.webp" width="100%" alt="Konverta di Windows dan di HP Android"></p>

<p align="center">
  <a href="https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta.apk"><img src="docs/gambar/tombol-android.webp" height="62" alt="Unduh untuk Android"></a>
  &nbsp;
  <a href="https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta-Setup.msi"><img src="docs/gambar/tombol-windows.webp" height="62" alt="Unduh untuk Windows"></a>
</p>

# Konverta

**Bahasa Indonesia** · [English](docs/README.en.md)

Ubah format video, audio, foto, dan PDF, atau jadikan foto dokumen sebagai scan yang rapi. Semua file diproses di perangkatmu dan tidak pernah diunggah. Gratis, tanpa iklan, dan open source.

Dibuat oleh **musa-cmyk · Ruang Digital** · [Dukung pengembangan](https://saweria.co/pixeldev) · [Lisensi GPL-3.0-or-later + NOTICE](#lisensi)

## Cara pakai

<p align="center">
  <img src="docs/gambar/hp-1-pilih.webp" width="160" alt="Langkah 1: layar utama dengan tombol Pilih file dan Scan kamera">
  <img src="docs/gambar/hp-2-format.webp" width="160" alt="Langkah 2: donat berisi pilihan format untuk sebuah foto">
  <img src="docs/gambar/hp-3-atur.webp" width="160" alt="Langkah 3: layar Atur scan dengan pilihan filter, kertas, dan kualitas">
  <img src="docs/gambar/hp-4-hasil.webp" width="160" alt="Langkah 4: PDF hasil scan siap dibuka atau dibagikan">
</p>

1. **Pilih file**, atau tekan **Bagikan → Konverta** dari Galeri atau WhatsApp.
2. **Ketuk format** di donat. Pilihannya menyesuaikan jenis file.
3. **Atur hasilnya** kalau memilih Scan. Format lain langsung diproses.
4. **Buka hasilnya**, atau bagikan. File tersimpan di **Download/Konverta**.

## Tampilan lain

<p align="center">
  <img src="docs/gambar/hp-sudut.webp" width="160" alt="Empat titik di sudut kertas yang bisa digeser">
  <img src="docs/gambar/hp-potong.webp" width="160" alt="Penggeser untuk mengambil sebagian video">
  <img src="docs/gambar/hp-gelap.webp" width="160" alt="Konverta dengan tema gelap">
</p>

Kertas yang miring diluruskan otomatis, dan sudutnya bisa digeser sendiri. Video dan audio bisa dipotong sebelum diubah. Tema mengikuti pengaturan HP.

### Di Windows

<p align="center">
  <img src="docs/gambar/windows-terang.webp" width="330" alt="Atur scan di Windows, tema terang">
  <img src="docs/gambar/windows-gelap.webp" width="330" alt="Pilihan format video di Windows, tema gelap">
</p>

<sub>Layar diambil langsung dari Konverta 1.1.44. Lembar "Menanam Kangkung" dan videonya adalah contoh buatan sendiri.</sub>

## Fitur

| Dari | Menjadi |
|---|---|
| **Video** | MP3, M4A, MP4, MP4 720p, versi kecil, versi untuk WhatsApp (sekitar 15 MB), video tanpa suara, GIF |
| **Audio** | MP3, M4A |
| **Foto** | JPG, PNG, WEBP, HEIC, ukuran lebih kecil, PDF, scan dokumen, teks atau DOCX dari tulisan di foto |
| **PDF** | DOCX, TXT, gambar per halaman, gabung, pisah, kompres |
| **TXT** | PDF, DOCX |
| **DOCX** | PDF atau TXT (teksnya saja, tanpa gambar dan format) |

| | HP Android | Windows |
|---|---|---|
| Semua perubahan format di atas | Ada | Ada, kecuali simpan ke HEIC |
| Banyak file sekaligus | Ada | Ada |
| Potong video dan audio | Ada | Ada |
| Scan dokumen dari foto | Ada | Ada |
| Kamera scan dengan jepret otomatis | Ada | Belum |
| Baca tulisan dari gambar (Arab, Indonesia, Inggris) | Ada | Ada |
| Tema terang dan gelap | Ada | Ada |
| Bagikan aplikasi ke teman | APK atau link | Link |
| Pemberitahuan versi baru | Ada | Ada |

<details>
<summary><b>Rincian format dan batasannya</b></summary>

- **Video yang terbaca:** MP4, MOV, MKV, WEBM, 3GP, dan lainnya. **Audio:** MP3, M4A, AAC, WAV, FLAC, OGG, OPUS, AMR, dan lainnya. **Foto:** JPG, PNG, WEBP, HEIC, GIF, BMP, AVIF.
- **MP3** tersedia dalam 192, 320, dan 128 kbps. **Kompres** menghasilkan video 720p sekitar 1,5 Mbps.
- **Potong dulu** berlaku untuk MP3, M4A, MP4, 720p, Kompres, WhatsApp, Bisu, dan GIF. Tanpa dipotong, GIF mengambil 15 detik pertama; dengan dipotong, paling lama 30 detik.
- **HEIC dan AVIF** terbaca di Android 9 ke atas (AVIF di Android 12 ke atas). Menyimpan HEIC butuh Android 9 ke atas dan HP yang punya encoder HEVC.
- **OCR** (membaca tulisan dari gambar) bekerja tanpa internet memakai Tesseract, dan bahasanya dipilih otomatis dari halaman pertama. PDF hasil scan juga dibaca saat diubah ke DOCX atau TXT. Periksa ulang hasilnya: harakat, angka, dan simbol seperti ﷺ sering keliru.

</details>

<details>
<summary><b>Rincian scan dokumen</b></summary>

Pilih foto lalu ketuk **Scan**, atau di HP ketuk **Scan kamera**. Layar *Atur scan* menampilkan hasilnya sebelum disimpan sebagai PDF atau JPG.

- **Atur sudut:** geser 4 titik ke sudut kertas dengan bantuan kaca pembesar, dan putar kiri atau kanan. Tepi kertas paling mudah dikenali di atas alas yang lebih gelap.
- **Filter:** Asli, Warna bersih, Hitam-putih, dan Abu-abu, ditampilkan berdampingan.
- **Kertas:** ukuran asli, A4, atau F4/Folio (215 × 330 mm). **Kualitas:** kecil, sedang, atau tinggi.
- **Teks PDF bisa dicari dan disalin:** hasil OCR ditaruh sebagai teks tak terlihat di atas gambar.
- **Banyak halaman:** tambah, hapus, dan ubah urutannya.
- **Kamera Konverta (HP)** menyorot tepi kertas langsung dan memotret sendiri saat kertas diam. Jepret otomatis bisa dimatikan. Kamera butuh izin; fotonya tidak pernah diunggah.

</details>

## Memasang di HP

1. Ketuk tombol **Unduh untuk Android** di atas. Butuh Android 8 ke atas.
2. Buka file APK-nya, lalu izinkan **Instal dari sumber ini**.
3. Versi berikutnya diberitahukan lewat ikon lonceng, dan bisa langsung dipasang di atas versi lama.

> Pindah dari versi 1.1.23 ke bawah perlu menghapus aplikasi lama sekali, karena versi itu masih memakai tanda tangan yang berbeda.

## Memasang di Windows

1. Klik tombol **Unduh untuk Windows** di atas, lalu jalankan installer-nya. Tidak perlu hak admin.
2. Kalau Windows memperingatkan, pilih **More info → Run anyway**. Peringatan muncul karena installer belum bersertifikat.
3. Buka **Konverta** dari menu Start, lalu seret file ke jendelanya. Hasil disimpan di sebelah file aslinya.

Tidak ingin memasang? Ambil `Konverta-Windows-Portable-….zip` di [Releases](https://github.com/musa-cmyk/konverta/releases/latest), ekstrak, lalu jalankan `Konverta.exe`.

## Membagikan ke teman

Ketuk ikon bagikan di sebelah lonceng (di Windows juga ada di menu **Bantuan**).

- **Kirim aplikasinya (.apk):** mengirim aplikasi yang terpasang di HP lewat Quick Share, Bluetooth, atau WhatsApp. Temanmu tetap bisa menerima versi baru seperti biasa.
- **Kirim link unduhan:** link yang selalu mengunduh versi terbaru.

Login, file, dan pengaturanmu tidak ikut terkirim.

## Dukung Proyek Ini

Konverta gratis dan semua fiturnya terbuka untuk semua orang. Kalau aplikasi ini membantu, kamu bisa mentraktir kopi pengembangnya lewat **[Saweria](https://saweria.co/pixeldev)** (QRIS, e-wallet, atau transfer).

Donasi tidak membuka fitur apa pun. Aplikasi hanya bertanya setelah 10 konversi berhasil, dan pertanyaan itu bisa dimatikan dengan **Jangan tampilkan lagi**.

## Untuk pengembang

<details>
<summary><b>Cara kerja</b></summary>

- **MP3 (HP):** suara dibaca dengan MediaCodec bawaan Android, lalu ditulis dengan [LAME](https://lame.sourceforge.io/) 3.99.5 yang ikut dikompilasi dari `app/src/main/cpp/lame`.
- **M4A, MP4, 720p, Kompres (HP):** [Media3 Transformer](https://developer.android.com/media/media3/transformer) memakai encoder bawaan HP.
- **Video dan audio (Windows):** FFmpeg yang ikut di dalam aplikasi, jadi tetap jalan tanpa internet.
- **GIF (HP):** frame diambil dengan MediaMetadataRetriever, lalu ditulis oleh `GifEncoder.java`.
- **Foto (HP):** ImageDecoder atau BitmapFactory, dan HeifWriter untuk HEIC.
- **PDF:** PdfRenderer dan [PdfBox-Android](https://github.com/TomRoush/PdfBox-Android) di HP, Apache PDFBox di Windows. File DOCX ditulis oleh `DocxWriter.java` dan dibaca oleh `DocxText.java`.
- **Scan:** `DocScanner.kt` mencari kertas, meluruskan, dan membersihkannya; `ScanPdf.kt` menulis PDF dengan lapisan teks. Keduanya dipakai bersama oleh HP dan Windows.
- **OCR:** Tesseract, dengan model Arab, Indonesia, dan Inggris di dalam aplikasi.

</details>

<details>
<summary><b>Struktur folder</b></summary>

```
app/                   aplikasi Android
  src/main/cpp/        LAME + pembungkus JNI
  src/main/java/…/     MainActivity, MainViewModel, model/, convert/, standar/, ui/
desktop/               Konverta untuk Windows (Compose Desktop, FFmpeg, PDFBox)
core/                  kode bersama: scan, penyusun teks PDF (Arab), DOCX, GIF
scanui/                tampilan bersama: pembuka beranimasi dan layar Atur scan
standar/               modul bersama: lonceng, update, donasi, identitas aplikasi
meta/info.json         pengumuman yang tampil di lonceng
uji/                   uji dan pemotret layar di emulator Android dan Windows
docs/gambar/           gambar README dan perangkainya
```

Menambah format: tambahkan entri di `Action` (`model/Formats.kt`), lalu tangani di `Converters.convertOne`.

</details>

<details>
<summary><b>Build sendiri</b></summary>

Setiap perubahan kode di `main` memicu GitHub Actions untuk menguji, membangun APK dan installer Windows, lalu menerbitkannya di Releases. Perubahan di `README.md`, `docs/`, dan `uji/` saja tidak menerbitkan versi baru.

**Lewat GitHub:** fork repo ini, lalu buka tab **Actions**. Isi dua secret berikut di Settings → Secrets → Actions, karena tanpa itu rilis di `main` dihentikan:

- `KONVERTA_KEYSTORE_BASE64`: file kunci `.p12` dalam bentuk base64.
- `KONVERTA_KEYSTORE_PASSWORD`: kata sandi kunci itu.

**Android di komputer:** buka folder ini di Android Studio, atau jalankan `./gradlew :app:assembleRelease`. Hasilnya di `app/build/outputs/apk/release/app-release.apk`. Tanpa kunci di atas, APK memakai kunci debug komputermu, jadi tidak bisa dipasang di atas versi resmi.

**Windows:** taruh `ffmpeg.exe` di `desktop/resources/windows/`, lalu jalankan `gradlew :desktop:packageMsi`. Untuk mencoba langsung: `gradlew :desktop:run` (memakai FFmpeg dari PATH).

</details>

<details>
<summary><b>Memperbarui gambar di README</b></summary>

Lakukan ini setiap kali tampilan aplikasi berubah, setelah versinya dirilis.

1. Di tab Actions, jalankan **Potret layar untuk README**. Workflow ini memotret rilis terbaru di emulator Android dan di Windows, dengan bahan contoh dari `uji/contoh`.
2. Unduh kedua hasilnya (`potret-hp` dan `potret-windows`) ke satu folder.
3. Jalankan `python3 docs/gambar/susun.py <folder>`, periksa gambarnya, lalu commit.

Kalau susunan donat berubah, sesuaikan letak irisan Scan di bagian `env` pada `.github/workflows/potret.yml`.

</details>

<details>
<summary><b>Lonceng: pengumuman dan pemberitahuan versi baru</b></summary>

Aplikasi membaca dua alamat, paling sering sekali tiap 6 jam (atau saat **Periksa sekarang** ditekan):

1. [`meta/info.json`](meta/info.json) di branch `main`, untuk pengumuman.
2. Rilis terbaru di GitHub Releases, untuk pemberitahuan **Update tersedia**.

Tidak ada pelacakan atau data yang dikirim. Saat offline, aplikasi memakai salinan terakhir.

Untuk menulis pengumuman, edit `meta/info.json` lalu commit ke `main`. Contoh:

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
    "message": "Aplikasi ini gratis, tanpa iklan, dan open source. Kalau terbantu, traktir kopi pengembangnya"
  }
}
```

| Kolom | Keterangan |
|---|---|
| `id` | Unik dan jangan diubah setelah terbit, karena dipakai untuk status "sudah dibaca" |
| `type` | `info`, `update`, atau `penting` (muncul sekali sebagai dialog) |
| `url` | Boleh kosong; memunculkan tombol **Buka** |
| `pinned` | `true` menaruhnya paling atas |
| `minVersion`, `maxVersion` | Boleh kosong; membatasi versi aplikasi yang melihatnya |
| `trakteer`, `github` | Kalau diisi, tombolnya muncul di layar donasi |

Pemberitahuan versi baru muncul saat ada rilis bertag `vX.Y.Z` yang lebih tinggi dari versi terpasang. Tombolnya mengunduh berkas yang bernomor versi. Update tidak pernah dipaksa.

Setiap rilis juga berisi salinan bernama tetap untuk dibagikan: [Konverta.apk](https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta.apk) dan [Konverta-Setup.msi](https://github.com/musa-cmyk/konverta/releases/latest/download/Konverta-Setup.msi).

</details>

## Lisensi

Konverta berlisensi **GNU General Public License v3.0 or later (GPL-3.0-or-later)**, lihat [LICENSE](LICENSE), dengan satu **ketentuan tambahan pasal 7(b)** di [NOTICE](NOTICE): setiap salinan atau karya turunan wajib tetap menampilkan atribusi **"Dibuat oleh musa-cmyk · Ruang Digital"** beserta tautan ke https://github.com/musa-cmyk/konverta di layar **Tentang** aplikasi.

Atribusi ini hanya tampil di aplikasi. File hasil konversi tidak pernah diberi watermark.

Lisensi ini berlaku sejak versi 1.1. Rilis sebelumnya (tag `build-1` sampai `build-15`) tetap berlisensi MIT seperti saat dirilis.

<details>
<summary><b>Komponen pihak ketiga</b></summary>

Semuanya kompatibel dengan GPL-3.0. Rincian lengkap ada di [NOTICE](NOTICE).

| Komponen | Lisensi | Keterangan |
|---|---|---|
| LAME | LGPL 2 | Sumbernya di `app/src/main/cpp/lame` (lihat `COPYING`), dibangun terpisah sebagai `libmp3lame.so` |
| FFmpeg | GPL | Versi Windows, dari [BtbN/FFmpeg-Builds](https://github.com/BtbN/FFmpeg-Builds), dijalankan sebagai program terpisah. Kode sumber: https://github.com/FFmpeg/FFmpeg |
| PdfBox-Android, Apache PDFBox | Apache-2.0 | |
| Tesseract, Tesseract4Android, Tess4J, model tessdata_fast | Apache-2.0 | |
| AndroidX, Jetpack Compose, Media3, Compose Multiplatform | Apache-2.0 | |
| TwelveMonkeys ImageIO | BSD-3-Clause | Versi Windows |

</details>

Konsep dan desain donatnya terinspirasi [Filee](https://github.com/KnifeLemon/Filee) © Myeonggu Kim (KnifeLemon), MIT. Konverta bukan aplikasi resmi Filee.
