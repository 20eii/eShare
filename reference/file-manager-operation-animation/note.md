# File Manager — Animasi Popup Salin/Tempel dan Hapus

## Baseline
- Repository: `20eii/eShare`
- Baseline branch: `main`
- Baseline commit: `b035c280218f027987c5844f254425020c844531`
- Work branch: `fix/file-manager-operation-motion`

## Audit awal
- Salin/tempel, pindah, hapus, kompres, dan ekstrak memakai `showManagerOperationProgress()` dan komponen progres yang sama.
- Dialog progres memakai `Dialog` non-cancelable, kartu horizontal, ring persentase, dan orbit dekoratif.
- Ring menerima nilai progres langsung; `EShareOrbitRingView.progressValue` hanya memanggil `invalidate()`, sehingga perubahan persentase dapat terlihat meloncat.
- `managerOperationAnimator` sudah dideklarasikan dan dibersihkan, tetapi belum dipakai untuk menganimasikan nilai progres.
- Dialog belum memiliki transisi masuk/keluar khusus.
- Konfirmasi hapus tetap menggunakan `AlertDialog` standar. Itu tahap konfirmasi, berbeda dari popup aktivitas penghapusan.
- Update progres di-throttle sekitar 90 ms dan operasi singkat ditahan minimal 500 ms. Kedua perilaku ini dipertahankan.

## Perubahan
1. Gunakan `ValueAnimator` untuk menginterpolasi ring dan angka persentase dari nilai lama ke nilai terbaru.
2. Tambahkan transisi masuk (fade + scale ringan) dan keluar (fade + scale ringan) pada popup aktivitas.
3. Pastikan animator dibatalkan saat dialog ditutup/dismiss dan tidak memperbarui UI dialog yang sudah tidak aktif.
4. Pertahankan alur operasi file, throttle progres, durasi minimum tampilan, dan callback setelah dismiss.
5. Tidak mengubah AlertDialog konfirmasi hapus pada pekerjaan animasi ini.

## Validasi
Build, test, dan CI belum dijalankan pada tahap implementasi ini.
