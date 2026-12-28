package id.piringku.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/** Klien Worker PiringKu. Semua panggilan jaringan jalankan dari thread latar. */
class Api(private val db: Db) {

    private fun minta(path: String, method: String, body: JSONObject?): JSONObject {
        val url = db.serverUrl
        if (url.isBlank()) throw IllegalStateException("Alamat server belum diisi di Pengaturan")
        val conn = URL(url + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.setRequestProperty("Authorization", "Bearer " + db.deviceToken)
        if (body != null) {
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        val kode = conn.responseCode
        val stream = if (kode in 200..299) conn.inputStream else conn.errorStream
        // errorStream bisa null bila server menjawab error tanpa body.
        val teks = if (stream == null) ""
            else BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
        val json = try { JSONObject(teks) } catch (e: Exception) { JSONObject() }
        if (kode !in 200..299) {
            throw IllegalStateException(json.optString("error", "Server menjawab HTTP $kode"))
        }
        return json
    }

    fun analyze(e: FoodEntry, mode: String = "foto", barcode: String? = null): FoodEntry {
        val body = JSONObject().apply {
            put("mode", mode)
            put("keterangan", e.keterangan)
            if (e.fotoBase64 != null) {
                put("fotoBase64", e.fotoBase64); put("mimeType", "image/jpeg")
            }
            if (e.teksMentah.isNotBlank()) put("teks", e.teksMentah)
            if (barcode != null) put("barcode", barcode)
        }
        val r = minta("/analyze", "POST", body)
        e.nama = r.optString("nama", e.nama.ifBlank { "Makanan" })
        e.kkal = r.optInt("kkal"); e.protein = r.optInt("protein")
        e.lemak = r.optInt("lemak"); e.karbo = r.optInt("karbo")
        e.porsi = r.optString("porsi", e.porsi)
        e.komentar = r.optString("komentar")
        e.menungguHitung = false
        return e
    }

    fun chat(pesan: String, konteks: JSONObject, riwayat: JSONArray): String {
        val body = JSONObject().apply {
            put("pesan", pesan); put("konteks", konteks); put("riwayat", riwayat)
        }
        return minta("/chat", "POST", body).optString("jawaban")
    }

    fun onboarding(p: Profile): Pair<Kebutuhan, String> {
        val r = minta("/onboarding", "POST", p.toJson())
        val k = Kebutuhan(
            r.optInt("bmr"), r.optInt("tdee"), r.optInt("targetKkal"),
            r.optInt("protein"), r.optInt("lemak"), r.optInt("karbo"),
            r.optDouble("bmi"), r.optDouble("idealMin"), r.optDouble("idealMax")
        )
        return k to r.optString("penjelasan")
    }

    /** Kirim data gabungan + foto yang belum tersinkron. */
    fun sync() {
        val fotoBaru = db.belumSinkron().filter { it.fotoBase64 != null }
        val body = JSONObject().apply {
            put("data", db.dataSinkron())
            put("foto", JSONArray().apply {
                fotoBaru.forEach {
                    put(JSONObject().apply { put("id", it.id); put("base64", it.fotoBase64) })
                }
            })
        }
        minta("/sync", "POST", body)
        db.belumSinkron().forEach { it.tersinkron = true; db.simpanMakanan(it) }
    }

    fun insight(): JSONObject? {
        val r = minta("/insight", "GET", null)
        return if (r.isNull("insight")) null else r.optJSONObject("insight")
    }
}
