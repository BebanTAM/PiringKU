# PiringKu Worker (jembatan Cloudflare)

Aplikasi Android tidak memegang kunci Gemini. Aplikasi mengirim foto/teks ke Worker ini,
Worker memanggil Gemini, hasil hitungan kembali ke HP. Data catatan/profil/berat dan foto
kompres disimpan di KV; Muse membaca/menulis wawasan mingguan lewat endpoint `/insight`.

## Endpoint

| Method | Path | Auth | Isi |
|---|---|---|---|
| GET | `/` | - | cek hidup |
| POST | `/analyze` | DEVICE_TOKEN | `{fotoBase64?, mimeType?, teks?, barcode?, mode?: foto\|label, keterangan?}` -> `{nama,kkal,protein,lemak,karbo,porsi,komentar}` |
| POST | `/chat` | DEVICE_TOKEN | `{pesan, konteks, riwayat}` -> `{jawaban, oleh:"Gemini"}` |
| POST | `/onboarding` | DEVICE_TOKEN | jawaban konsultasi -> BMR/TDEE/target/makro dari rumus Mifflin-St Jeor + penjelasan Gemini |
| POST | `/sync` | DEVICE_TOKEN | `{data, foto:[{id,base64}]}` simpan ke KV |
| GET | `/sync` / `/sync?foto=<id>` | DEVICE_TOKEN | ambil data / satu foto |
| GET | `/insight` | DEVICE_TOKEN | wawasan Muse terakhir |
| POST | `/insight` | ADMIN_TOKEN | `{teks, tanggal?}` Muse menulis wawasan |

Auth: header `Authorization: Bearer <token>` (atau `x-device-token`).

## Deploy (dilakukan Hasan sendiri, secret tidak pernah lewat chat)

1. Buat namespace KV: dashboard Cloudflare > Workers & Pages > KV, atau
   `npx wrangler kv namespace create PIRINGKU_KV`. Salin id-nya ke `wrangler.toml`.
2. Isi secret lewat dashboard (Worker > Settings > Variables and Secrets) atau CLI:
   `npx wrangler secret put GEMINI_API_KEY`, `... DEVICE_TOKEN`, `... ADMIN_TOKEN`.
   DEVICE_TOKEN = kata sandi panjang acak buatan sendiri; token yang sama dimasukkan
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
