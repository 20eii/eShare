# eShare

**Berbagi file antarperangkat Android melalui koneksi lokal.** eShare dibuat agar proses kirim dan terima file terasa praktis, dengan alur Sharing Area, QR koneksi, dan File Manager dalam satu aplikasi.

<p align="center">
  <a href="https://20eii.github.io/eShare-588/"><strong>Website Resmi</strong></a> ·
  <a href="https://20eii.github.io/eShare-588/#updates"><strong>Update & Download</strong></a> ·
  <a href="https://20eii.github.io/eShare-588/#privacy"><strong>Privacy Policy</strong></a> ·
  <a href="https://github.com/20eii/eShare-588/releases"><strong>GitHub Releases</strong></a>
</p>

## Tentang eShare

eShare adalah aplikasi Android native berbasis Kotlin untuk transfer file melalui jaringan lokal. Pada alur transfer langsung, file dikirim dari perangkat pengirim ke perangkat penerima melalui koneksi lokal; koneksi internet tidak diperlukan untuk proses transfer tersebut.

### Fitur utama

- **Sharing Area** — perangkat penerima membuat area berbagi lokal.
- **QR koneksi** — membantu perangkat pengirim bergabung ke Sharing Area.
- **Kirim & terima file** — transfer file melalui koneksi TCP lokal.
- **File Manager** — menjelajahi file dan mengakses hasil penerimaan.
- **Folder penerimaan** — file hasil transfer disimpan di `Download/eShare`.
- **Status transfer** — menampilkan status dan progres proses berbagi.
- **Invite** — membagikan informasi undangan melalui opsi berbagi perangkat.

> Fitur dan kompatibilitas dapat berubah mengikuti versi aplikasi. Baca catatan pada setiap GitHub Release.

## Download dan update

Unduh aplikasi hanya dari kanal resmi:

1. Buka [GitHub Releases](https://github.com/20eii/eShare-588/releases/latest).
2. Baca catatan versi dan perubahan.
3. Unduh file APK yang tersedia pada bagian **Assets**.
4. Buka APK di perangkat Android dan ikuti konfirmasi sistem untuk memasang atau memperbarui aplikasi.

Website eShare menampilkan rilis terbaru secara otomatis dari GitHub Releases:
**https://20eii.github.io/eShare-588/#updates**

### Menerbitkan rilis baru

Workflow Android CI menyiapkan APK dan akan membuat GitHub Release saat tag versi `v*` didorong, selama konfigurasi signing release tersedia di GitHub Actions Secrets.

1. Naikkan `versionCode` dan `versionName` pada `app/build.gradle.kts`.
2. Pastikan secret signing berikut sudah tersedia: `ANDROID_KEYSTORE_BASE64`, `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, dan `ANDROID_KEY_PASSWORD`.
3. Buat dan dorong tag versi, misalnya `v0.2.1`.
4. Pantau workflow **Android CI**. Setelah build dan verifikasi tanda tangan berhasil, APK release akan dipublikasikan ke GitHub Releases.
5. Website akan mengambil versi terbaru dan tautan APK dari GitHub Releases API secara otomatis.

Jika signing belum dikonfigurasi, workflow hanya menyediakan artifact unsigned untuk pengujian; artifact tersebut tidak dipublikasikan sebagai update release.

Pastikan APK berasal dari repositori `20eii/eShare-588`. Android dapat meminta izin instalasi dari sumber yang dipilih. Jangan memasang APK dari sumber yang tidak dikenal.

## Cara menggunakan

### Menerima file

1. Buka eShare pada perangkat penerima.
2. Pilih **Mulai Terima** untuk membuat Sharing Area.
3. Ikuti instruksi koneksi dan tampilkan QR.
4. Minta perangkat pengirim memindai QR dan menyetujui permintaan koneksi Android.
5. File yang berhasil diterima tersedia di folder `Download/eShare`.

### Mengirim file

1. Buka eShare pada perangkat pengirim.
2. Pilih **Scan QR Penerima** dan pindai QR dari perangkat penerima.
3. Pilih file yang ingin dikirim.
4. Setujui permintaan koneksi Wi-Fi dari Android bila muncul.
5. Mulai transfer dan pantau statusnya.

Kedua perangkat perlu berada dalam jangkauan koneksi lokal. Nama menu atau dialog dapat berbeda tergantung versi Android dan produsen perangkat.

## Izin Android

eShare meminta izin sesuai fitur yang digunakan, antara lain:

- **Nearby Wi-Fi Devices** pada Android versi yang mendukung izin tersebut untuk operasi perangkat/jaringan Wi-Fi terdekat.
- **Location** pada versi Android tertentu karena persyaratan sistem untuk operasi Wi-Fi.
- **Akses file** untuk memilih, membaca, menyimpan, dan mengelola file.
- **Notifikasi** untuk menampilkan informasi aktivitas transfer.
- **Bluetooth** saat pengguna memilih alur undangan Bluetooth.
- **Install packages** hanya ketika pengguna memilih memasang file APK.

Izin dapat dikelola kembali melalui pengaturan Android. Beberapa fitur tidak akan berfungsi jika izin terkait ditolak.

## Privasi dan keamanan

- Transfer file langsung dirancang berjalan melalui jaringan lokal, bukan melalui server penyimpanan eShare.
- Kode QR Sharing Area dapat memuat informasi koneksi lokal. Bagikan hanya kepada orang/perangkat yang dipercaya.
- File yang diterima disimpan secara lokal di perangkat.
- Jika mengirim log diagnostik, periksa kontennya terlebih dahulu sebelum membagikannya.
- Pemindaian kode dapat menggunakan Google Play services. Aplikasi eksternal yang dipilih untuk berbagi tunduk pada kebijakan penyedia masing-masing.

Baca [Privacy Policy](https://20eii.github.io/eShare-588/#privacy) untuk penjelasan lebih lengkap.

## Build dari source

Persyaratan pengembangan:

- Android SDK dengan compile SDK 34.
- JDK 17.
- Gradle Wrapper yang disertakan pada repository.

Build lokal:

```bash
./gradlew testDebugUnitTest assembleDebug
```

APK debug berada di:

```
app/build/outputs/apk/debug/app-debug.apk
```

Build dan artefak APK juga disediakan melalui GitHub Actions pada workflow **Android CI**. Untuk distribusi publik, gunakan APK pada GitHub Releases setelah memeriksa tag, catatan rilis, dan sumber build.

## Website dan GitHub Pages

Website statis berada di `index.html` pada root repository. Untuk menerbitkannya melalui GitHub Pages:

1. Buka **Settings → Pages** pada repository.
2. Pilih **Deploy from a branch**.
3. Pilih branch `main` dan folder `/(root)`.
4. Simpan, lalu tunggu GitHub Pages menerbitkan website.

Alamat website yang digunakan aplikasi:

- Website: https://20eii.github.io/eShare-588/
- Update: https://20eii.github.io/eShare-588/#updates
- Privacy Policy: https://20eii.github.io/eShare-588/#privacy

Website membaca rilis terbaru melalui GitHub Releases API. Jika belum ada rilis publik atau API sedang tidak tersedia, tombol update tetap mengarah ke halaman Releases.

## Kontribusi dan laporan masalah

Laporkan bug, usulan fitur, atau masalah keamanan melalui [GitHub Issues](https://github.com/20eii/eShare-588/issues). Sertakan versi aplikasi, versi Android, tipe perangkat, dan langkah untuk mereproduksi masalah. Jangan sertakan password Wi-Fi, QR undangan aktif, atau data pribadi.

## Lisensi

Lihat file lisensi pada repository jika tersedia. Penggunaan dan distribusi binary harus mengikuti ketentuan lisensi yang berlaku.
