# Memento 1.0.4

Album foto privat dari file zip. Terkunci PIN, tersimpan di dalam aplikasi, dilihat satu foto satu layar.
Package: `com.ishar.memento`. Android 8.0+ (minSdk 26), portrait. Tanpa library, tanpa internet, tanpa Room.

## Cara membangun APK tanpa komputer
1. Buat repo GitHub baru, unggah semua isi folder ini (termasuk folder `.github`).
2. Buka tab Actions, jalankan "Build APK" (otomatis jalan juga setiap push).
3. Setelah hijau, buka run-nya, unduh artifact `Memento-debug-apk`, ekstrak, pasang `app-debug.apk`.

## Struktur
- `Theme.kt`    warna kertas/emas (terang dan gelap), tombol, helper
- `Store.kt`    daftar album, sort, posisi terakhir, putaran per foto, PIN (hash PBKDF2)
- `Zips.kt`     pindai zip (tingkat atas saja), urut natural, salin, dekode foto, cover
- `PinScreen.kt`, `AlbumsScreen.kt`, `ViewerScreen.kt` tiga layar utama
- `ShareProvider.kt` menyajikan satu foto ke menu berbagi tanpa FileProvider/AndroidX

## Keputusan yang saya ambil karena PRD belum menetapkan (ubah jika perlu)
- Panjang PIN 4 angka: `PinStore.LENGTH` di Store.kt.
- Lupa PIN: tidak ada pemulihan. Jalan keluarnya zip asli atau hasil export.
- Salah PIN 5 kali: tunggu 30 detik, lalu menggandakan sampai 8 menit.
- Kunci ulang jika aplikasi di latar belakang lebih dari 60 detik: `MainActivity.RELOCK_AFTER_MS`.
- Isi layar disembunyikan hanya di daftar aplikasi terbaru (bukan saat mirroring ke TV): `MainActivity.SECURE_WHEN_HIDDEN`.
- Tombol Export ada di baris album, bersama Rename dan Delete.
- Delete selalu meminta konfirmasi satu kali. Export memilih tujuan lewat pemilih file Android.
- Share membagikan file foto asli (putaran tidak ikut).
- Font Libre Caslon dan Hanken Grotesk opsional: lihat `app/src/main/assets/fonts/README.txt`.
- Add album bisa memilih banyak zip sekaligus; diproses satu per satu dengan progres "Album 2 of 5".
- Viewer: kontrol (judul, Rotate, Share, Previous, Next) tersembunyi secara default; ketuk layar untuk menampilkan, otomatis hilang setelah `ViewerScreen.AUTO_HIDE_MS`. Status bar dan tombol navigasi sistem juga disembunyikan.
- Nama zip rilis selalu `Memento-<versionName>.zip` (contoh `Memento-1.0.2.zip`), isinya satu folder `Memento/`.
- Build otomatis: setiap push ke GitHub menjalankan `.github/workflows/build.yml` dan menghasilkan artifact `Memento-debug-apk`.
- Viewer memakai ScrollView standar (Pager.kt): geser jari ke atas = foto berikut, ke bawah = sebelumnya; perintah suara "scroll down/up" juga memindah tepat satu foto. Roda mouse, D-pad, Page Up/Down dan volume (`VOLUME_KEYS_MOVE`) juga bisa. Layar tetap portrait.
- Mirroring ke TV: layar kedua (HDMI/USB-C atau Miracast) menampilkan foto penuh tanpa kontrol (Presentation). Google Cast "Screen cast" hanya meniru layar HP.
- Penandatanganan: `app/memento.keystore` dipakai untuk semua build (debug dan release). JANGAN dihapus atau diganti, kalau tidak aplikasi tidak bisa di-update dan harus install ulang. Simpan salinannya.
- Setiap rilis: naikkan `versionCode` dan `versionName` di `app/build.gradle.kts`, nama zip `Memento-<versionName>.zip`.
