package id.piringku.app

import android.content.Intent
import android.os.Bundle
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import kotlin.concurrent.thread

/** Konsultasi awal ~14 pertanyaan, satu per layar. Angka target dari rumus,
 *  Gemini (lewat Worker) hanya menjelaskan; offline memakai rumus lokal yang sama. */
class OnboardingActivity : AppCompatActivity() {
    private lateinit var db: Db
    private val profil = Profile()
    private var langkah = 0
    private lateinit var wadah: LinearLayout

    private data class Soal(
        val tanya: String, val petunjuk: String, val angka: Boolean = false,
        val pilihan: List<Pair<String, String>>? = null, // label -> nilai
        val simpan: (String) -> Unit
    )

    private val soal: List<Soal> by lazy {
        listOf(
            Soal("Halo! Nama panggilanmu siapa?", "Nama") { profil.nama = it },
            Soal(
                "Jenis kelaminmu?", "", pilihan = listOf("Pria" to "pria", "Wanita" to "wanita")
            ) { profil.jenisKelamin = it },
            Soal("Umurmu berapa tahun?", "Mis. 24", angka = true) { profil.umur = it.toIntOrNull() ?: 24 },
            Soal("Tinggi badanmu berapa cm?", "Mis. 172", angka = true) {
                profil.tinggiCm = it.replace(',', '.').toDoubleOrNull() ?: 172.0
            },
            Soal("Berat badanmu sekarang berapa kg?", "Mis. 88", angka = true) {
                profil.beratKg = it.replace(',', '.').toDoubleOrNull() ?: 88.0
            },
            Soal("Target beratmu berapa kg?", "Mis. 75", angka = true) {
                profil.targetBeratKg = it.replace(',', '.').toDoubleOrNull() ?: profil.beratKg
            },
            Soal(
                "Kerja/aktivitas harianmu seperti apa?", "",
                pilihan = listOf(
                    "Duduk, jarang bergerak" to "jarang",
                    "Gerak ringan" to "ringan",
                    "Kerja berdiri / jalan seharian" to "berdiri",
                    "Kerja fisik berat" to "aktif"
                )
            ) { profil.aktivitas = it },
            Soal("Jam kerjamu jam berapa sampai jam berapa?", "Mis. 06:30-16:40, istirahat 09:00, 11:45, 14:30") {
                profil.jamKerja = it
            },
            Soal("Olahraga rutin? Kalau iya, apa dan seberapa sering?", "Mis. tidak ada / jalan kaki 2x seminggu") {
                profil.olahraga = it
            },
            Soal("Pola makanmu sehari-hari bagaimana?", "Mis. sarapan seadanya, siang di tempat kerja, malam sekalian pulang") {
                profil.polaMakan = it
            },
            Soal("Pernah diet sebelumnya? Bagaimana hasilnya?", "Mis. setengah-setengah, gagal karena lapar dan capek") {
                profil.riwayatDiet = it
            },
            Soal("Ada kondisi kesehatan atau obat rutin?", "Mis. tidak ada") {
                profil.kondisiKesehatan = it
            },
            Soal("Minuman/jajan yang sering: kopi, es teh manis, gorengan?", "Mis. kopi hitam tanpa gula sering, yang lain jarang") {
                profil.minumanJajan = it
            },
            Soal(
                "Timbang dan hitung ulang kebutuhan tiap berapa hari?", "",
                pilihan = listOf("7 hari (disarankan)" to "7", "14 hari" to "14", "30 hari" to "30")
            ) { profil.intervalTimbangHari = it.toIntOrNull() ?: 7 }
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        wadah = Ui.kolom(this, 20)
        setContentView(Ui.gulir(this, wadah))
        tampil()
    }

    private fun tampil() {
        wadah.removeAllViews()
        if (langkah >= soal.size) { selesai(); return }
        val s = soal[langkah]
        wadah.addView(Ui.teks(this, "Pertanyaan ${langkah + 1} dari ${soal.size}", 13f, redup = true))
        wadah.addView(Ui.judul(this, s.tanya))
        if (s.pilihan != null) {
            s.pilihan.forEach { (label, nilai) ->
                wadah.addView(Ui.tombol(this, label, utama = false) {
                    s.simpan(nilai); langkah++; tampil()
                })
            }
        } else {
            val input: EditText = Ui.input(this, s.petunjuk, angka = s.angka)
            wadah.addView(input)
            wadah.addView(Ui.tombol(this, if (langkah == soal.size - 1) "Hitung kebutuhanku" else "Lanjut") {
                s.simpan(input.text.toString().trim()); langkah++; tampil()
            })
        }
        if (langkah > 0) {
            wadah.addView(Ui.tombol(this, "Kembali", utama = false) { langkah--; tampil() })
        }
    }

    private fun selesai() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Menghitung kebutuhanmu..."))
        thread {
            var penjelasan = ""
            val kebutuhan = try {
                val (k, p) = Api(db).onboarding(profil)
                penjelasan = p; k
            } catch (e: Exception) {
                penjelasan = "Server belum terhubung, jadi target dihitung dengan rumus yang sama " +
                    "langsung di HP. Nanti bisa dihitung ulang sesudah server diisi di Pengaturan."
                Calc.hitung(profil)
            }
            runOnUiThread { tampilHasil(kebutuhan, penjelasan) }
        }
    }

    private fun tampilHasil(k: Kebutuhan, penjelasan: String) {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Target harianmu, ${profil.nama.ifBlank { "teman" }}"))
        wadah.addView(Ui.teks(this, "Kebutuhan dasar (BMR): ${k.bmr} kkal"))
        wadah.addView(Ui.teks(this, "Kebutuhan total (TDEE): ${k.tdee} kkal"))
        wadah.addView(Ui.judul(this, "${k.targetKkal} kkal / hari", 28f))
        wadah.addView(Ui.teks(this, "Protein ${k.protein} g  •  Lemak ${k.lemak} g  •  Karbohidrat ${k.karbo} g"))
        wadah.addView(Ui.teks(this, "BMI sekarang ${k.bmi}. Rentang berat sehat untuk tinggimu: ${k.idealMin}-${k.idealMax} kg.", redup = true))
        if (penjelasan.isNotBlank()) wadah.addView(Ui.teks(this, penjelasan))
        wadah.addView(Ui.tombol(this, "Mulai pakai PiringKu") {
            Calc.terapkan(profil, k)
            profil.onboardingSelesai = true
            profil.timbangTerakhir = System.currentTimeMillis()
            db.simpanProfil(profil)
            db.simpanBerat(WeightEntry(kg = profil.beratKg))
            SyncWorker.jadwalkan(this)
            Toast.makeText(this, "Selamat datang di PiringKu", Toast.LENGTH_SHORT).show()
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        })
    }
}
