# PiringKu

Aplikasi Android pribadi penghitung kalori untuk Hasan, dibangun sesuai keputusan
Grill Me 28 Des 2026 (`../grill-me.md`). Fungsi/alur meniru contoh Calsee
(`../bedah-video-calsee.md`), tetapi nama, logo, dan aset sendiri, tanpa paywall.

## Arsitektur

```
HP Hasan (APK PiringKu)
   |  foto kompres / teks / catatan   (token perangkat)
   v
Cloudflare Worker (worker/)  -- secret GEMINI_API_KEY -->  Gemini (hitung + chat pelatih)
   |  KV: data catatan/profil/berat, foto:<id>, insight, masuk (antrean entri chat)
   v
VM Muse  -- membaca data, menulis wawasan mingguan lewat POST /insight (ADMIN_TOKEN),
            memasukkan catatan chat lewat POST /entri (ADMIN_TOKEN)
```

- Gemini menghitung makanan dan menjawab chat pelatih (dilabeli Gemini di aplikasi).
- Muse mengawasi tren dan menulis wawasan mingguan pas timbang; tampil di halaman Wawasan.
- Sinkron dua arah (v1.2, tombstone penghapusan): tombol **Sinkronkan** di Beranda (juga di Pengaturan +
  WorkManager) menarik dulu data server — termasuk entri yang Muse masukkan dari chat
  lewat `POST /entri` — menggabungkannya tanpa menimpa catatan lokal, lalu mengirim
  snapshot lokal + ack + daftar id terhapus; entri yang dihapus tidak muncul lagi.
  Detail alur di `worker/README.md`.
- Angka target kalori selalu dari rumus Mifflin-St Jeor (Worker, cadangan lokal di HP),
  Gemini hanya menjelaskan — tidak menebak angka.
- Foto dikompres di HP (~1280px JPEG) lalu disimpan; catatan offline masuk antrean
  WorkManager dan terkirim/terhitung saat online lagi.
- Tanpa pengingat, tanpa kunci aplikasi, tanpa aktivitas/Health Connect.
  Barcode + foto label gizi ada tapi opsional.

## 1. Deploy Worker (sekali, oleh Hasan sendiri)

Lihat `worker/README.md`. Ringkasnya: buat namespace KV, isi id-nya di
`worker/wrangler.toml`, isi secret `GEMINI_API_KEY`, `DEVICE_TOKEN`, `ADMIN_TOKEN`
lewat dashboard Cloudflare atau `wrangler secret put`, lalu `wrangler deploy`.
**Secret tidak pernah dikirim lewat chat.**

## 2. Build APK lewat GitHub Actions

VM Muse tidak punya Java/Android SDK dan RAM-nya sempit, jadi APK tidak dibangun di VM.

1. Buat repo GitHub pribadi, unggah isi folder `piringku/` ini sebagai root repo
   (workflow ada di `.github/workflows/build-apk.yml`).
2. Buka tab **Actions** > **Build APK PiringKu** > **Run workflow**
   (atau push perubahan di `android/`).
3. Sesudah hijau, unduh artifact **piringku-apk-debug**, isinya `app-debug.apk`.
4. Workflow memasang Gradle 8.7 sendiri (`gradle/actions/setup-gradle`), jadi
   tidak butuh gradle wrapper jar. `android/gradle/wrapper/gradle-wrapper.properties`
   disertakan untuk kelengkapan; wrapper jar bisa dibuat nanti dengan
   `gradle wrapper --gradle-version 8.7` bila ada Gradle lokal.

Versi: AGP 8.5.2, Kotlin 2.0.20, Gradle 8.7, JDK 17, compile/target SDK 34, min SDK 26.

## 3. Install di HP

1. Salin `app-debug.apk` ke HP, ketuk untuk install (izinkan "install dari sumber ini"
   bila Android bertanya). Ini APK debug untuk pemakaian pribadi, bukan Play Store.
2. Buka PiringKu, isi konsultasi awal (~14 pertanyaan).
3. Di **Pengaturan**, isi alamat Worker (`https://piringku.<subdomain>.workers.dev`)
   dan token perangkat yang sama dengan secret `DEVICE_TOKEN`.
4. Catat makanan lewat tombol **+ Catat**: foto kamera/galeri (catat menyusul dengan
   jam dari EXIF, bisa diubah), teks, favorit, riwayat, barcode/label opsional.

Update berikutnya: build ulang di Actions, install APK baru menimpa yang lama
(data lokal tetap, selama package id sama `id.piringku.app`).

## Batas jujur — belum teruji

Source ini ditulis di VM tanpa Android SDK. Yang sudah dicek: sintaks JavaScript Worker
(`node --check`) dan XML/JSON seperlunya. Yang **belum** terverifikasi:

- Build APK asli di GitHub Actions (kemungkinan ada error compile kecil yang harus
  diperbaiki dari log Actions pertama).
- Deploy Worker asli dan panggilan Gemini asli (butuh secret Hasan).
- Jalan di HP asli: kamera/galeri/EXIF, barcode ML Kit, widget, antre offline WorkManager.
- Akurasi perkiraan kalori Gemini untuk makanan beli (minyak/santan/gula tersembunyi);
  angka adalah perkiraan konsisten, tren timbangan mingguan adalah buktinya.
- Batas KV paket gratis (lihat `worker/README.md`).
