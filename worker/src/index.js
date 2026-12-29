// PiringKu — jembatan Cloudflare Worker
// Aplikasi Android -> Worker ini -> Gemini. Kunci Gemini hanya di secret Worker.
// Data catatan/profil/berat/foto-kompres disimpan di KV (binding PIRINGKU_KV).
// Secret yang wajib diisi Hasan sendiri (dashboard Cloudflare / wrangler secret put):
//   GEMINI_API_KEY, DEVICE_TOKEN, ADMIN_TOKEN
// Variabel opsional: GEMINI_MODEL (default "gemini-3.5-flash-lite")

const JSON_HEADERS = { "content-type": "application/json; charset=utf-8" };

function json(data, status = 200) {
  return new Response(JSON.stringify(data), { status, headers: JSON_HEADERS });
}
function err(message, status = 400) {
  return json({ ok: false, error: message }, status);
}
function authed(request, expected) {
  if (!expected) return false;
  const h = request.headers.get("authorization") || "";
  const token = h.startsWith("Bearer ") ? h.slice(7) : request.headers.get("x-device-token") || "";
  return token.length > 0 && token === expected;
}
async function readJson(request) {
  try { return await request.json(); } catch { return null; }
}

// ---------- Rumus kebutuhan (Mifflin-St Jeor) ----------
// Gemini TIDAK menebak angka target; angka selalu dari rumus ini.
export function hitungKebutuhan(p) {
  const berat = Number(p.beratKg), tinggi = Number(p.tinggiCm), umur = Number(p.umur);
  const targetBerat = Number(p.targetBeratKg || berat);
  const pria = (p.jenisKelamin || "pria").toLowerCase().startsWith("p");
  if (!(berat > 30 && berat < 300 && tinggi > 100 && tinggi < 230 && umur >= 10 && umur < 100)) {
    return null;
  }
  const bmr = Math.round(10 * berat + 6.25 * tinggi - 5 * umur + (pria ? 5 : -161));
  const faktor = {
    jarang: 1.2,          // duduk, jarang bergerak
    ringan: 1.375,        // gerak ringan 1-3 hari/minggu
    berdiri: 1.5,         // kerja berdiri / jalan seharian
    aktif: 1.65,          // kerja fisik berat / olahraga rutin
    sangat_aktif: 1.8,
  }[p.aktivitas] || 1.375;
  const tdee = Math.round(bmr * faktor);
  // Defisit aman: 500 kkal, tidak lebih dari 25% TDEE, lantai aman per jenis kelamin.
  let target = tdee;
  if (targetBerat < berat - 0.5) target = tdee - Math.min(500, Math.round(tdee * 0.25));
  else if (targetBerat > berat + 0.5) target = tdee + 300;
  const lantai = pria ? 1500 : 1200;
  target = Math.max(target, lantai);
  const protein = Math.round(Math.min(berat, targetBerat) * 1.8); // ~1,8 g/kg
  const lemak = Math.round((target * 0.25) / 9);
  const karbo = Math.max(0, Math.round((target - protein * 4 - lemak * 9) / 4));
  const bmi = +(berat / Math.pow(tinggi / 100, 2)).toFixed(1);
  const idealMin = +(18.5 * Math.pow(tinggi / 100, 2)).toFixed(1);
  const idealMax = +(24.9 * Math.pow(tinggi / 100, 2)).toFixed(1);
  return { bmr, tdee, targetKkal: target, protein, lemak, karbo, bmi, idealMin, idealMax };
}

// ---------- Gemini ----------
// Retry otomatis untuk kegagalan sesaat (bug 29 Des 2026: hitung pertama
// selalu error, hitung ulang manual baru berhasil — jalur kodenya sama persis,
// jadi kegagalannya sesaat di sisi Gemini/server). Maks 3 percobaan total,
// jeda 600ms lalu 1500ms, jauh di bawah readTimeout aplikasi 60 detik.
// Error permanen TIDAK di-retry: kunci belum diisi, HTTP 400/401/403/404
// (model/kunci salah harus langsung kelihatan, bukan ditelan retry).
const GEMINI_RETRY_STATUS = new Set([429, 500, 502, 503, 504]);
const GEMINI_JEDA_MS = [600, 1500];

async function geminiSekali(env, parts) {
  if (!env.GEMINI_API_KEY) throw new Error("GEMINI_API_KEY belum diisi di secret Worker");
  const model = env.GEMINI_MODEL || "gemini-3.5-flash-lite";
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${model}:generateContent`;
  const res = await fetch(url, {
    method: "POST",
    headers: { "content-type": "application/json", "x-goog-api-key": env.GEMINI_API_KEY },
    body: JSON.stringify({
      contents: [{ role: "user", parts }],
      generationConfig: { temperature: 0.4, responseMimeType: "application/json" },
    }),
  });
  if (!res.ok) {
    const e = new Error(`Gemini HTTP ${res.status}: ${(await res.text()).slice(0, 300)}`);
    e.status = res.status;
    throw e;
  }
  const data = await res.json();
  const text = data?.candidates?.[0]?.content?.parts?.map((x) => x.text || "").join("") || "";
  return text;
}
function parseJsonLoose(text) {
  const bersih = text.replace(/```json|```/g, "").trim();
  const awal = bersih.indexOf("{"), akhir = bersih.lastIndexOf("}");
  if (awal < 0 || akhir < awal) throw new Error("Jawaban Gemini bukan JSON");
  return JSON.parse(bersih.slice(awal, akhir + 1));
}
// Panggil Gemini + parse JSON dengan retry kegagalan sesaat:
// fetch error, HTTP 429/500/502/503/504, jawaban kosong/bukan JSON.
async function geminiJson(env, parts) {
  let errorTerakhir;
  for (let percobaan = 0; percobaan < 3; percobaan++) {
    try {
      return parseJsonLoose(await geminiSekali(env, parts));
    } catch (e) {
      errorTerakhir = e;
      const permanen =
        String(e?.message || "").includes("GEMINI_API_KEY belum diisi") ||
        (typeof e?.status === "number" && !GEMINI_RETRY_STATUS.has(e.status));
      if (permanen || percobaan === 2) throw e;
      await new Promise((resolve) => setTimeout(resolve, GEMINI_JEDA_MS[percobaan]));
    }
  }
  throw errorTerakhir;
}

async function handleAnalyze(request, env) {
  const body = await readJson(request);
  if (!body) return err("Body JSON tidak valid");
  const keterangan = String(body.keterangan || "").slice(0, 500);
  const mode = body.mode || (body.fotoBase64 ? "foto" : "teks");
  const instruksi =
    "Kamu ahli gizi untuk aplikasi PiringKu. Perkirakan nutrisi makanan Indonesia berikut. " +
    "Jawab HANYA JSON valid tanpa markdown dengan kunci: nama (string singkat Bahasa Indonesia), " +
    "kkal (angka), protein (gram angka), lemak (gram angka), karbo (gram angka), " +
    "porsi (string, mis. '1 piring'), komentar (1-2 kalimat Bahasa Indonesia santai, jujur soal perkiraan). " +
    "Perhitungkan minyak/santan/gula tersembunyi makanan beli. Jangan mengarang merek bila tidak terlihat.";
  const parts = [{ text: instruksi }];
  if (mode === "label" && body.fotoBase64) {
    parts.push({ text: "Foto ini label informasi nilai gizi kemasan. Baca angkanya persis dari label, sesuaikan dengan porsi yang dimakan. " + keterangan });
  } else if (body.fotoBase64) {
    parts.push({ text: "Foto makanan terlampir. " + (keterangan ? "Keterangan pengguna: " + keterangan : "") });
  } else if (body.teks) {
    parts.push({ text: "Makanan: " + String(body.teks).slice(0, 500) + (keterangan ? ". Keterangan: " + keterangan : "") });
  } else if (body.barcode) {
    parts.push({ text: "Produk kemasan dengan barcode " + String(body.barcode).slice(0, 32) + ". Bila tidak tahu produknya persis, perkirakan dari keterangan: " + keterangan });
  } else {
    return err("Isi fotoBase64, teks, atau barcode");
  }
  if (body.fotoBase64) {
    parts.push({ inlineData: { mimeType: body.mimeType || "image/jpeg", data: body.fotoBase64 } });
  }
  const hasil = await geminiJson(env, parts);
  return json({
    ok: true,
    nama: String(hasil.nama || "Makanan"),
    kkal: Math.round(Number(hasil.kkal) || 0),
    protein: Math.round(Number(hasil.protein) || 0),
    lemak: Math.round(Number(hasil.lemak) || 0),
    karbo: Math.round(Number(hasil.karbo) || 0),
    porsi: String(hasil.porsi || "1 porsi"),
    komentar: String(hasil.komentar || ""),
  });
}

async function handleChat(request, env) {
  const body = await readJson(request);
  if (!body?.pesan) return err("Isi pesan");
  const konteks = JSON.stringify(body.konteks || {}).slice(0, 4000);
  const riwayat = Array.isArray(body.riwayat) ? body.riwayat.slice(-10) : [];
  const parts = [{
    text:
      "Kamu pelatih diet Gemini di aplikasi PiringKu. Jawab Bahasa Indonesia santai, singkat, praktis, " +
      "berbasis makanan beli (warteg/kantin/Indomaret), tanpa menyuruh masak, tanpa diet kelaparan. " +
      "Jawab HANYA JSON: {\"jawaban\": \"...\"}. Konteks pengguna (profil, target, catatan hari ini): " +
      konteks + "\nRiwayat: " + JSON.stringify(riwayat).slice(0, 3000) +
      "\nPesan pengguna: " + String(body.pesan).slice(0, 1000),
  }];
  const hasil = await geminiJson(env, parts);
  return json({ ok: true, jawaban: String(hasil.jawaban || ""), oleh: "Gemini" });
}

async function handleOnboarding(request, env) {
  const body = await readJson(request);
  if (!body) return err("Body JSON tidak valid");
  const hitung = hitungKebutuhan(body);
  if (!hitung) return err("Data umur/tinggi/berat tidak masuk akal");
  let penjelasan = "";
  try {
    const parts = [{
      text:
        "Jelaskan hasil hitungan kebutuhan kalori ini ke pengguna dalam Bahasa Indonesia santai, 3-5 kalimat, " +
        "tanpa mengubah angkanya. Jawab HANYA JSON {\"penjelasan\":\"...\"}. " +
        "Jawaban konsultasi: " + JSON.stringify(body).slice(0, 3000) +
        " Hasil rumus: " + JSON.stringify(hitung),
    }];
    penjelasan = String((await geminiJson(env, parts)).penjelasan || "");
  } catch (e) {
    penjelasan = "Targetmu dihitung dari rumus kebutuhan (BMR/TDEE) dengan defisit aman, bukan tebakan. " +
      "Protein dijaga supaya kenyang. Nanti disesuaikan lagi dari tren timbanganmu.";
  }
  return json({ ok: true, ...hitung, penjelasan });
}

// ---------- Sinkron KV (dua arah, v1.2) ----------
// Kunci: "data" (profil+catatan+berat, tanpa foto), "foto:<id>" (base64 foto kompres),
// "insight" (wawasan Muse), "masuk" (antrean entri makanan dari Muse lewat POST /entri,
// menunggu ditarik aplikasi), "terhapus" (tombstone: id entri yang sudah dihapus pengguna,
// supaya snapshot lama tidak menghidupkannya lagi). Batas KV: nilai maks 25 MiB per kunci,
// baca/tulis kuota paket gratis terbatas — lihat README worker.
const MAKS_MASUK = 500; // batas wajar antrean entri masuk
const MAKS_TERHAPUS = 500; // tombstone yang dipertahankan (terbaru)

async function bacaDaftar(env, kunci) {
  const raw = await env.PIRINGKU_KV.get(kunci);
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}
const bacaMasuk = (env) => bacaDaftar(env, "masuk");
const bacaTerhapus = async (env) =>
  (await bacaDaftar(env, "terhapus")).map((id) => String(id)).filter(Boolean);

// Gabungkan id baru ke tombstone server, dedupe, simpan maks 500 terbaru.
async function catatTerhapus(env, idsBaru) {
  const lama = await bacaTerhapus(env);
  const gabungan = [...lama];
  const ada = new Set(lama);
  for (const id of idsBaru) {
    const bersih = String(id || "").trim();
    if (!bersih || ada.has(bersih)) continue;
    gabungan.push(bersih);
    ada.add(bersih);
  }
  const hasil = gabungan.slice(-MAKS_TERHAPUS);
  if (hasil.length !== lama.length || hasil.some((id, i) => id !== lama[i])) {
    await env.PIRINGKU_KV.put("terhapus", JSON.stringify(hasil));
  }
  return hasil;
}

// Muse memasukkan catatan dari chat (ADMIN_TOKEN). Entri masuk antrean "masuk";
// aplikasi menariknya saat sinkron berikutnya, lalu meng-ack id yang sudah digabungkan.
async function handleEntriPost(request, env) {
  const body = await readJson(request);
  if (!body || !Array.isArray(body.entri)) return err("Body harus {entri: [...]}");
  const masuk = await bacaMasuk(env);
  const idAda = new Set(masuk.map((e) => e?.id).filter(Boolean));
  const terhapus = new Set(await bacaTerhapus(env));
  let diterima = 0;
  for (const e of body.entri.slice(0, 100)) {
    if (!e || typeof e !== "object") continue;
    const id = String(e.id || "").trim();
    if (!id || idAda.has(id) || terhapus.has(id)) continue; // dedupe + tombstone
    if (masuk.length >= MAKS_MASUK) break;
    masuk.push({ ...e, id });
    idAda.add(id);
    diterima++;
  }
  if (diterima > 0) await env.PIRINGKU_KV.put("masuk", JSON.stringify(masuk));
  return json({ ok: true, diterima, menunggu: masuk.length });
}

async function handleSyncPost(request, env) {
  const body = await readJson(request);
  if (!body) return err("Body JSON tidak valid");
  // Tombstone (v1.2): id yang dihapus pengguna dicatat permanen di server.
  // Aplikasi lama tidak mengirim "hapus" — tetap kompatibel.
  const hapusBaru = Array.isArray(body.hapus) ? body.hapus.slice(0, 500) : [];
  const terhapus = new Set(await catatTerhapus(env, hapusBaru));
  if (body.data) {
    // Saring entri terhapus dari snapshot yang dikirim, termasuk snapshot
    // aplikasi lama yang masih membawa entri yang sudah dihapus di server.
    if (Array.isArray(body.data.makanan)) {
      body.data.makanan = body.data.makanan.filter((e) => !terhapus.has(String(e?.id || "")));
    }
    await env.PIRINGKU_KV.put("data", JSON.stringify(body.data));
  }
  if (Array.isArray(body.foto)) {
    for (const f of body.foto.slice(0, 50)) {
      if (f?.id && f?.base64 && !terhapus.has(String(f.id))) {
        await env.PIRINGKU_KV.put("foto:" + f.id, String(f.base64));
      }
    }
  }
  // Ack entri "masuk" yang sudah digabungkan aplikasi; entri terhapus juga
  // dibuang dari antrean. Aplikasi lama (v1.0) tidak mengirim ack.
  const ack = new Set((Array.isArray(body.ack) ? body.ack : []).map((id) => String(id)));
  const masuk = await bacaMasuk(env);
  const sisa = masuk.filter((e) => {
    const id = String(e?.id || "");
    return !ack.has(id) && !terhapus.has(id);
  });
  if (sisa.length !== masuk.length) {
    await env.PIRINGKU_KV.put("masuk", JSON.stringify(sisa));
  }
  return json({ ok: true, tersimpan: new Date().toISOString(), terhapus: [...terhapus] });
}
async function handleSyncGet(request, env) {
  const url = new URL(request.url);
  const fotoId = url.searchParams.get("foto");
  if (fotoId) {
    const base64 = await env.PIRINGKU_KV.get("foto:" + fotoId);
    return base64 ? json({ ok: true, id: fotoId, base64 }) : err("Foto tidak ditemukan", 404);
  }
  const raw = await env.PIRINGKU_KV.get("data");
  const masuk = await bacaMasuk(env);
  const terhapus = await bacaTerhapus(env);
  return json({ ok: true, data: raw ? JSON.parse(raw) : null, masuk, terhapus });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname.replace(/\/$/, "") || "/";
    try {
      if (path === "/" && request.method === "GET") {
        return json({ ok: true, layanan: "PiringKu Worker", versi: 3 });
      }
      // Wawasan: Muse menulis dengan ADMIN_TOKEN terpisah; aplikasi membaca dengan DEVICE_TOKEN.
      if (path === "/insight" && request.method === "POST") {
        if (!authed(request, env.ADMIN_TOKEN)) return err("Token admin salah", 401);
        const body = await readJson(request);
        if (!body?.teks) return err("Isi teks wawasan");
        const insight = { teks: String(body.teks).slice(0, 8000), tanggal: body.tanggal || new Date().toISOString(), oleh: "Muse" };
        await env.PIRINGKU_KV.put("insight", JSON.stringify(insight));
        return json({ ok: true });
      }
      // Entri dari Muse (catatan chat): antre di "masuk", ditarik aplikasi saat sinkron.
      if (path === "/entri" && request.method === "POST") {
        if (!authed(request, env.ADMIN_TOKEN)) return err("Token admin salah", 401);
        return await handleEntriPost(request, env);
      }
      if (!authed(request, env.DEVICE_TOKEN)) return err("Token perangkat salah", 401);
      if (path === "/analyze" && request.method === "POST") return await handleAnalyze(request, env);
      if (path === "/chat" && request.method === "POST") return await handleChat(request, env);
      if (path === "/onboarding" && request.method === "POST") return await handleOnboarding(request, env);
      if (path === "/sync" && request.method === "POST") return await handleSyncPost(request, env);
      if (path === "/sync" && request.method === "GET") return await handleSyncGet(request, env);
      if (path === "/insight" && request.method === "GET") {
        const raw = await env.PIRINGKU_KV.get("insight");
        return json({ ok: true, insight: raw ? JSON.parse(raw) : null });
      }
      return err("Endpoint tidak ditemukan", 404);
    } catch (e) {
      return err(String(e?.message || e), 500);
    }
  },
};
