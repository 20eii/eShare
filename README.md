# eShare

App Android native (Kotlin) buat transfer file lokal tanpa internet, mirip SHAREit versi MVP.

## Cara kerja

- HP penerima menekan **Mulai Terima**: app menyalakan hotspot lokal
  (`startLocalOnlyHotspot`), lalu menampilkan QR berisi SSID, password, IP, dan port.
- HP pengirim menekan **Scan QR Penerima**, memilih file, lalu menekan **Kirim File**.
  App join ke hotspot penerima pakai `WifiNetworkSpecifier` (muncul popup persetujuan
  dari sistem), lalu mengirim file lewat socket TCP ke IP penerima port 8888.
- File yang diterima tersimpan di folder `Download/eShare`.

## Build di GitHub Actions

1. Buat repo baru kosong di GitHub (jangan centang README biar tidak konflik).
2. Upload **isi folder eShare ini** ke root repo. Bukan folder eShare-nya,
   tapi isinya: `app`, `settings.gradle.kts`, `build.gradle.kts`, dan seterusnya.
3. Pastikan folder `.github` ikut ke-upload. Di root repo harus ada
   `.github/workflows/build.yml`. Kalau folder `.github` tidak kelihatan di
   file manager HP, buat file itu manual di GitHub lalu copy isi `build.yml`
   yang ada di root zip ini.
4. Buka tab **Actions**, tunggu workflow **Build eShare APK** hijau.
5. Download artifact **eShare-debug-apk**, extract, install `app-debug.apk`
   di 2 HP.

## Test pertama

1. HP A: buka eShare, tekan **Mulai Terima**, izinkan permission.
   Tunggu QR muncul. Catat SSID, password, dan IP yang tampil.
2. HP B: tekan **Scan QR Penerima**, arahkan ke QR di HP A.
3. HP B: tekan **Pilih File**, pilih 1 file kecil dulu buat test.
4. HP B: tekan **Kirim File**, setujui popup join Wi-Fi dari sistem.
5. Cek folder `Download/eShare` di HP A.

Kalau gagal, catat tulisan status terakhir di kedua HP (termasuk IP yang tampil
di HP A), itu bahan buat revisi berikutnya.

## Catatan

- Minimal Android 10 (API 29), target Android 14 (API 34).
- Scan QR pakai Google Code Scanner, jadi HP pengirim butuh Google Play services.
  Kalau scan gagal, SSID, password, dan IP bisa diketik manual.
- Ini APK debug buat test, belum signing release.

## v0.2.0

- QR sekarang format ESHARE2, menyertakan tipe keamanan hotspot
  (WPA2/WPA3) dari `SoftApConfiguration.getSecurityType()`.
- HP pengirim join sesuai tipe itu (`setWpa3Passphrase` /
  `setWpa2Passphrase`), dan otomatis coba tipe satunya kalau gagal.
- Mode kirim sekarang juga meminta izin NEARBY_WIFI_DEVICES
  (Android 13+) / ACCESS_FINE_LOCATION (Android 12 ke bawah).
- Kedua HP harus update ke versi ini, QR lama tidak membawa
  info tipe keamanan.
