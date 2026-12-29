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

    /**
     * Sinkron dua arah (v1.2, tombstone penghapusan):
     * 1. GET /sync dulu — kalau gagal, error dilempar dan TIDAK ada POST yang
     *    menimpa data server membabi buta.
     * 2. Tombstone server ("terhapus") digabungkan ke daftar lokal dan entri
     *    lokal ber-id itu dihapus. Entri "masuk"/data.makanan yang id-nya ada
     *    di tombstone TIDAK digabungkan lagi (dulu entri terhapus muncul lagi).
     * 3. Gabungkan entri "masuk" dan data.makanan / data.berat server yang
     *    id-nya belum ada lokal. Entri lokal yang sudah ada tidak ditimpa.
     * 4. POST snapshot lokal + foto belum sinkron + ack id "masuk" + "hapus"
     *    (tombstone lokal) supaya server mencatat penghapusan. Daftar lokal
     *    dipertahankan (maks 500) sebagai pengaman snapshot lama.
     */
    fun sync() {
        val jauh = minta("/sync", "GET", null)

        val terhapusServer = mutableListOf<String>()
        jauh.optJSONArray("terhapus")?.let { arr ->
            for (i in 0 until arr.length()) {
                val id = arr.optString(i)
                if (id.isNotBlank()) terhapusServer.add(id)
            }
        }
        if (terhapusServer.isNotEmpty()) {
            db.catatTerhapus(terhapusServer)
            val idLokal = db.semuaMakanan().map { it.id }.toSet()
            terhapusServer.filter { it in idLokal }.forEach { db.hapusMakanan(it) }
        }
        val tombstone = db.idTerhapus().toSet()

        val idMakananLokal = db.semuaMakanan().map { it.id }.toMutableSet()
        fun gabungMakanan(arr: JSONArray?, kumpulkanAck: MutableList<String>?) {
            if (arr == null) return
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isBlank()) continue
                if (id !in tombstone && id !in idMakananLokal) {
                    val e = FoodEntry.fromJson(o)
                    e.tersinkron = true
                    db.simpanMakanan(e)
                    idMakananLokal.add(id)
                }
                kumpulkanAck?.add(id)
            }
        }

        val ack = mutableListOf<String>()
        gabungMakanan(jauh.optJSONArray("masuk"), ack)
        val dataJauh = jauh.optJSONObject("data")
        if (dataJauh != null) {
            gabungMakanan(dataJauh.optJSONArray("makanan"), null)
            val beratJauh = dataJauh.optJSONArray("berat")
            if (beratJauh != null) {
                val idBeratLokal = db.semuaBerat().map { it.id }.toMutableSet()
                for (i in 0 until beratJauh.length()) {
                    val o = beratJauh.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank() || id in idBeratLokal) continue
                    db.simpanBerat(WeightEntry.fromJson(o))
                    idBeratLokal.add(id)
                }
            }
        }

        val fotoBaru = db.belumSinkron().filter { it.fotoBase64 != null }
        val body = JSONObject().apply {
            put("data", db.dataSinkron())
            put("foto", JSONArray().apply {
                fotoBaru.forEach {
                    put(JSONObject().apply { put("id", it.id); put("base64", it.fotoBase64) })
                }
            })
            put("ack", JSONArray(ack))
            put("hapus", JSONArray(db.idTerhapus()))
        }
        val hasil = minta("/sync", "POST", body)
        // Server mengonfirmasi tombstone-nya; gabungkan balik ke daftar lokal.
        hasil.optJSONArray("terhapus")?.let { arr ->
            val ids = (0 until arr.length()).map { arr.optString(it) }
            db.catatTerhapus(ids)
        }
        db.belumSinkron().forEach { it.tersinkron = true; db.simpanMakanan(it) }
    }

    fun insight(): JSONObject? {
        val r = minta("/insight", "GET", null)
        return if (r.isNull("insight")) null else r.optJSONObject("insight")
    }
}
