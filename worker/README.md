# PiringKu Worker (jembatan Cloudflare)

Aplikasi Android tidak memegang kunci Gemini. Aplikasi mengirim foto/teks ke Worker ini,
Worker memanggil Gemini, hasil hitungan kembali ke HP. Data catatan/profil/berat dan foto
kompres disimpan di KV; Muse membaca/menulis wawasan mingguan lewat endpoint `/insight`
dan memasukkan catatan dari chat lewat endpoint `/entri` (sinkron dua arah, v1.2).

## Endpoint

| Method | Path | Auth | Isi |
|---|---|---|---|
| GET | `/` | - | cek hidup |
| POST | `/analyze` | DEVICE_TOKEN | `{fotoBase64?, mimeType?, teks?, barcode?, mode?: foto\|label, keterangan?}` -> `{nama,kkal,protein,lemak,karbo,porsi,komentar}` |
| POST | `/chat` | DEVICE_TOKEN | `{pesan, konteks, riwayat}` -> `{jawaban, oleh:"Gemini"}` |
| POST | `/onboarding` | DEVICE_TOKEN | jawaban konsultasi -> BMR/TDEE/target/makro dari rumus Mifflin-St Jeor + penjelasan Gemini |
| POST | `/sync` | DEVICE_TOKEN | `{data, foto:[{id,base64}], ack?:[id], hapus?:[id]}` simpan ke KV, catat tombstone `hapus`, saring entri terhapus dari snapshot + antrean `masuk` |
| GET | `/sync` / `/sync?foto=<id>` | DEVICE_TOKEN | `{data, masuk:[entri menunggu], terhapus:[id]}` / satu foto |
| GET | `/insight` | DEVICE_TOKEN | wawasan Muse terakhir |
| POST | `/insight` | ADMIN_TOKEN | `{teks, tanggal?}` Muse menulis wawasan |
| POST | `/entri` | ADMIN_TOKEN | `{entri:[FoodEntry JSON]}` Muse memasukkan catatan chat ke antrean `masuk` (dedupe per id, id terhapus ditolak) |

Auth: header `Authorization: Bearer <token>` (atau `x-device-token`).

## Sinkron dua arah (v1.2)

1. Muse memasukkan catatan yang Hasan sebut di chat:
   `POST /entri` dengan ADMIN_TOKEN, body `{"entri":[{id, nama, kkal, protein, lemak,
   karbo, porsi, waktuMakan, waktu (epoch millis), keterangan, komentar, favorit}]}`.
   Id harus stabil/unik (mis. `chat-20261228-roti`) supaya kirim ulang tidak dobel.
   Entri masuk antrean KV `masuk` (maks 500, per kiriman maks 100).
2. Aplikasi (tombol **Sinkronkan** di Beranda, tombol Pengaturan, atau WorkManager)
   `GET /sync`, menggabungkan entri `masuk` + `data.makanan`/`data.berat` server yang
   id-nya belum ada lokal (lokal yang sudah ada tidak ditimpa). Entri ber-id tombstone
   tidak digabungkan; entri lokal ber-id tombstone server ikut dihapus.
3. Aplikasi `POST /sync` snapshot lokal terbaru + foto baru + `ack` id `masuk` yang
   sudah digabungkan + `hapus` (tombstone lokal, maks 500 terbaru). Worker mencatat
   tombstone di KV `terhapus` (maks 500), menyaring entri terhapus dari snapshot yang
   dikirim dan dari antrean `masuk`, dan menolak id terhapus di `POST /entri`.
   Jadi entri yang dihapus di HP tidak muncul lagi pada sinkron berikutnya.
4. Aplikasi lama tetap kompatibel: POST tanpa `ack`/`hapus` diterima; snapshot lama yang
   masih membawa entri terhapus disaring Worker sebelum disimpan.

## Deploy (dilakukan Hasan sendiri, secret tidak pernah lewat chat)

1. Buat namespace KV: dashboard Cloudflare > Workers & Pages > KV, atau
   `npx wrangler kv namespace create PIRINGKU_KV`. Salin id-nya ke `wrangler.toml`.
2. Isi secret lewat dashboard (Worker > Settings > Variables and Secrets) atau CLI:
   `npx wrangler secret put GEMINI_API_KEY`, `... DEVICE_TOKEN`, `... ADMIN_TOKEN`.
   DEVICE_TOKEN dibuat acak saat deploy, jangan ditulis di repo, lalu dimasukkan
   sekali di Pengaturan aplikasi PiringKu. ADMIN_TOKEN hanya dipegang Muse/VM.
3. Deploy: `npx wrangler deploy` dari folder `worker/`.
4. Catat URL `https://piringku.<subdomain>.workers.dev`, masukkan di Pengaturan aplikasi.

## Batas jujur KV

- Satu nilai KV maks 25 MiB; foto kompres ~200-400 KB per catatan, disimpan per kunci `foto:<id>`.
- Paket gratis KV: kuota baca/tulis harian terbatas (tulis jauh lebih kecil dari baca).
  Sinkron dirancang hemat: aplikasi mengirim data gabungan + foto baru saja, bukan tiap ketukan.
- KV konsisten akhirnya (eventually consistent): data yang baru ditulis bisa terlambat
  terlihat di lokasi lain sampai ~1 menit. Untuk satu pengguna ini tidak masalah.
- Foto di KV bukan cadangan permanen kelas arsip; Muse tetap menarik salinan ke VM saat review.
- Belum teruji deploy asli / Gemini asli saat source ini ditulis.
