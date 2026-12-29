package id.piringku.app

import android.content.ContentValues
import android.content.Context
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Penyimpanan lokal: SQLite (catatan + berat) dan SharedPreferences (profil + setelan server). */
class Db(context: Context) : SQLiteOpenHelper(context, "piringku.db", null, 1) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences("piringku", Context.MODE_PRIVATE)

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE makanan(
                id TEXT PRIMARY KEY, nama TEXT, kkal INTEGER, protein INTEGER, lemak INTEGER,
                karbo INTEGER, porsi TEXT, waktu_makan TEXT, waktu INTEGER, keterangan TEXT,
                komentar TEXT, favorit INTEGER, foto TEXT, menunggu INTEGER, teks_mentah TEXT,
                tersinkron INTEGER)"""
        )
        db.execSQL(
            """CREATE TABLE berat(
                id TEXT PRIMARY KEY, kg REAL, lemak_tubuh REAL, waktu INTEGER)"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}

    // ---------- Makanan ----------
    fun simpanMakanan(e: FoodEntry) {
        val v = ContentValues().apply {
            put("id", e.id); put("nama", e.nama); put("kkal", e.kkal); put("protein", e.protein)
            put("lemak", e.lemak); put("karbo", e.karbo); put("porsi", e.porsi)
            put("waktu_makan", e.waktuMakan); put("waktu", e.waktu); put("keterangan", e.keterangan)
            put("komentar", e.komentar); put("favorit", if (e.favorit) 1 else 0)
            put("foto", e.fotoBase64); put("menunggu", if (e.menungguHitung) 1 else 0)
            put("teks_mentah", e.teksMentah); put("tersinkron", if (e.tersinkron) 1 else 0)
        }
        writableDatabase.insertWithOnConflict("makanan", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun hapusMakanan(id: String) {
        writableDatabase.delete("makanan", "id=?", arrayOf(id))
        catatTerhapus(listOf(id))
    }

    // ---------- Tombstone penghapusan (v1.2) ----------
    // Id entri yang sudah dihapus, disimpan persisten (maks 500 terbaru) supaya
    // sinkron tidak menariknya lagi dari snapshot server dan penghapusan menyebar.
    fun idTerhapus(): List<String> {
        val raw = prefs.getString("terhapus_ids", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
        } catch (e: Exception) { emptyList() }
    }

    fun catatTerhapus(ids: Collection<String>) {
        val gabungan = idTerhapus().toMutableList()
        for (id in ids) {
            val bersih = id.trim()
            if (bersih.isNotBlank() && bersih !in gabungan) gabungan.add(bersih)
        }
        val hasil = gabungan.takeLast(500)
        prefs.edit().putString("terhapus_ids", JSONArray(hasil).toString()).apply()
    }

    private fun bacaMakanan(where: String?, args: Array<String>?): List<FoodEntry> {
        val hasil = mutableListOf<FoodEntry>()
        readableDatabase.query("makanan", null, where, args, null, null, "waktu DESC").use { c ->
            while (c.moveToNext()) {
                hasil += FoodEntry(
                    id = c.getString(0), nama = c.getString(1) ?: "", kkal = c.getInt(2),
                    protein = c.getInt(3), lemak = c.getInt(4), karbo = c.getInt(5),
                    porsi = c.getString(6) ?: "1 porsi", waktuMakan = c.getString(7) ?: "",
                    waktu = c.getLong(8), keterangan = c.getString(9) ?: "",
                    komentar = c.getString(10) ?: "", favorit = c.getInt(11) == 1,
                    fotoBase64 = c.getString(12), menungguHitung = c.getInt(13) == 1,
                    teksMentah = c.getString(14) ?: "", tersinkron = c.getInt(15) == 1
                )
            }
        }
        return hasil
    }

    fun makananHari(tanggal: Calendar): List<FoodEntry> {
        val awal = (tanggal.clone() as Calendar).apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
        }.timeInMillis
        val akhir = awal + 24L * 60 * 60 * 1000
        return bacaMakanan("waktu>=? AND waktu<?", arrayOf(awal.toString(), akhir.toString()))
            .sortedBy { it.waktu }
    }

    fun semuaMakanan(): List<FoodEntry> = bacaMakanan(null, null)
    fun favorit(): List<FoodEntry> = bacaMakanan("favorit=1", null)
    fun menungguHitung(): List<FoodEntry> = bacaMakanan("menunggu=1", null)
    fun belumSinkron(): List<FoodEntry> = bacaMakanan("tersinkron=0", null)

    /** Hari beruntun mencatat sampai hari ini (atau kemarin bila hari ini belum catat). */
    fun streak(): Int {
        val hariAda = semuaMakanan().map {
            val c = Calendar.getInstance().apply { timeInMillis = it.waktu }
            "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
        }.toSet()
        var streak = 0
        val c = Calendar.getInstance()
        fun kunci(cal: Calendar) = "${cal.get(Calendar.YEAR)}-${cal.get(Calendar.DAY_OF_YEAR)}"
        if (kunci(c) !in hariAda) c.add(Calendar.DAY_OF_YEAR, -1)
        while (kunci(c) in hariAda) {
            streak++; c.add(Calendar.DAY_OF_YEAR, -1)
        }
        return streak
    }

    fun rekorStreak(): Int {
        val hari = semuaMakanan().map {
            val c = Calendar.getInstance().apply {
                timeInMillis = it.waktu; set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            c.timeInMillis / 86400000L
        }.toSortedSet()
        var rekor = 0; var jalan = 0; var sebelum = Long.MIN_VALUE
        for (h in hari) {
            jalan = if (h == sebelum + 1) jalan + 1 else 1
            rekor = maxOf(rekor, jalan); sebelum = h
        }
        return rekor
    }

    // ---------- Berat ----------
    fun simpanBerat(w: WeightEntry) {
        val v = ContentValues().apply {
            put("id", w.id); put("kg", w.kg)
            if (w.lemakTubuh != null) put("lemak_tubuh", w.lemakTubuh) else putNull("lemak_tubuh")
            put("waktu", w.waktu)
        }
        writableDatabase.insertWithOnConflict("berat", null, v, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun semuaBerat(): List<WeightEntry> {
        val hasil = mutableListOf<WeightEntry>()
        readableDatabase.query("berat", null, null, null, null, null, "waktu ASC").use { c ->
            while (c.moveToNext()) {
                hasil += WeightEntry(
                    c.getString(0), c.getDouble(1),
                    if (c.isNull(2)) null else c.getDouble(2), c.getLong(3)
                )
            }
        }
        return hasil
    }

    // ---------- Profil & setelan ----------
    fun profil(): Profile {
        val raw = prefs.getString("profil", null) ?: return Profile()
        return try {
            Profile.fromJson(JSONObject(raw)).apply {
                onboardingSelesai = prefs.getBoolean("onboarding", false)
                timbangTerakhir = prefs.getLong("timbang_terakhir", 0L)
                val wm = prefs.getString("waktu_makan", null)
                if (wm != null) waktuMakan = wm.split("|").filter { it.isNotBlank() }
            }
        } catch (e: Exception) { Profile() }
    }

    fun simpanProfil(p: Profile) {
        prefs.edit()
            .putString("profil", p.toJson().toString())
            .putBoolean("onboarding", p.onboardingSelesai)
            .putLong("timbang_terakhir", p.timbangTerakhir)
            .putString("waktu_makan", p.waktuMakan.joinToString("|"))
            .apply()
    }

    var serverUrl: String
        get() = prefs.getString("server_url", "") ?: ""
        set(v) = prefs.edit().putString("server_url", v.trim().trimEnd('/')).apply()

    var deviceToken: String
        get() = prefs.getString("device_token", "") ?: ""
        set(v) = prefs.edit().putString("device_token", v.trim()).apply()

    /** Cache total hari ini untuk widget. */
    fun cacheWidget(teks: String) = prefs.edit().putString("widget_teks", teks).apply()
    fun teksWidget(): String = prefs.getString("widget_teks", "Sisa kalori hari ini: -") ?: "-"

    fun dataSinkron(): JSONObject = JSONObject().apply {
        put("profil", profil().toJson())
        put("makanan", JSONArray().apply { semuaMakanan().forEach { put(it.toJson()) } })
        put("berat", JSONArray().apply { semuaBerat().forEach { put(it.toJson()) } })
        put("diperbarui", System.currentTimeMillis())
    }
}
