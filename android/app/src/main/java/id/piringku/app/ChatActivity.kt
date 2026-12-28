package id.piringku.app

import android.os.Bundle
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.concurrent.thread

/** Chat pelatih instan — yang menjawab Gemini, dilabeli jujur sebagai Gemini. */
class ChatActivity : AppCompatActivity() {
    private lateinit var db: Db
    private lateinit var daftar: LinearLayout
    private lateinit var gulir: ScrollView
    private val riwayat = JSONArray()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        val akar = Ui.kolom(this)
        akar.addView(Ui.judul(this, "Chat pelatih (Gemini)"))
        akar.addView(Ui.teks(
            this,
            "Jawaban instan dari Gemini dengan konteks target dan catatan hari ini. " +
                "Wawasan mingguan dari Muse ada di halaman Wawasan.",
            13f, redup = true
        ))
        daftar = Ui.kolom(this, 0)
        gulir = Ui.gulir(this, daftar)
        gulir.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        akar.addView(gulir)
        val input = Ui.input(this, "Mis. sisa kuota segini, malam ini makan apa?")
        akar.addView(input)
        akar.addView(Ui.tombol(this, "Kirim") {
            val pesan = input.text.toString().trim()
            if (pesan.isNotEmpty()) {
                input.setText("")
                kirim(pesan)
            }
        })
        setContentView(akar)
        tambahPesan("Gemini", "Halo! Tanya saja soal menu, sisa kuota, atau pilihan makan berikutnya.")
    }

    private fun tambahPesan(siapa: String, teks: String) {
        val kartu = Ui.kartu(this)
        kartu.addView(Ui.teks(this, siapa, 12f, redup = true))
        kartu.addView(Ui.teks(this, teks))
        daftar.addView(kartu)
        gulir.post { gulir.fullScroll(ScrollView.FOCUS_DOWN) }
    }

    private fun konteks(): JSONObject {
        val p = db.profil()
        val hariIni = db.makananHari(Calendar.getInstance())
        return JSONObject().apply {
            put("profil", p.toJson())
            put("tercatatHariIni", JSONObject().apply {
                put("kkal", hariIni.sumOf { it.kkal })
                put("protein", hariIni.sumOf { it.protein })
                put("sisaKkal", p.targetKkal - hariIni.sumOf { it.kkal })
            })
            put("makananHariIni", JSONArray().apply { hariIni.forEach { put(it.toJson()) } })
        }
    }

    private fun kirim(pesan: String) {
        tambahPesan("Kamu", pesan)
        riwayat.put(JSONObject().apply { put("dari", "pengguna"); put("teks", pesan) })
        tambahPesan("Gemini", "Mengetik...")
        thread {
            val jawaban = try {
                Api(db).chat(pesan, konteks(), riwayat)
            } catch (e: Exception) {
                "Maaf, belum bisa menjawab: ${e.message}"
            }
            runOnUiThread {
                daftar.removeViewAt(daftar.childCount - 1)
                tambahPesan("Gemini", jawaban)
                riwayat.put(JSONObject().apply { put("dari", "gemini"); put("teks", jawaban) })
            }
        }
    }
}
