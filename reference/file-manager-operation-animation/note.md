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

## Status implementasi
- [x] Interpolasi ring dan angka persentase dengan `ValueAnimator` berdurasi 190 ms dan interpolator decelerate.
- [x] Transisi masuk popup: fade + scale dari 0.96 ke 1.0 selama 220 ms.
- [x] Transisi keluar popup: fade + scale ke 0.97 selama 160 ms.
- [x] Animator progres dibatalkan saat dismiss; callback hanya memperbarui popup yang masih aktif.
- [x] Durasi minimum popup 500 ms, throttle update 90 ms, orbit dekoratif, dan callback setelah dismiss dipertahankan.
- [x] Mekanisme salin/tempel, pindah, dan hapus tidak diubah.
- [x] Konfirmasi hapus standar tetap dipertahankan.

## Validasi
- Source diff diverifikasi terhadap baseline `main`: hanya `MainActivity.kt` dan note ini yang berubah.
- Build, test, dan CI belum dijalankan. Belum ada klaim compile/runtime pass.
- PR belum dibuat; branch disiapkan untuk review dan pemeriksaan build sesuai aturan repository.


## Penyempurnaan orbit outline kartu
- [x] Tambahkan dot hijau bercahaya yang bergerak mengelilingi lintasan rounded-rectangle pada outline kartu popup.
- [x] Tambahkan jejak cahaya pendek di belakang dot dan garis outline tipis.
- [x] Animasi berjalan saat view popup terpasang dan otomatis dibatalkan saat view dilepas.
- [x] Lapisan visual tidak menangkap sentuhan dan tidak mengubah alur operasi maupun tampilan persentase.
- [ ] Build/CI dan uji visual di perangkat setelah perubahan orbit.
