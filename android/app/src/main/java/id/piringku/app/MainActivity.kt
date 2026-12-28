package id.piringku.app

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread

/** Beranda, kalender, streak/lencana, progres, wawasan, pengaturan.
 *  Tanpa pengingat, tanpa kunci aplikasi, tanpa aktivitas/Health Connect (keputusan grill). */
class MainActivity : AppCompatActivity() {
    private lateinit var db: Db
    private lateinit var isi: LinearLayout
    private var tanggalDipilih: Calendar = Calendar.getInstance()
    private var rentangBeratHari = 30
    private var tabMakro = "kkal"
    private val fmtHari = SimpleDateFormat("EEE d MMM", Locale("in", "ID"))
    private val fmtJam = SimpleDateFormat("HH:mm", Locale("in", "ID"))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        if (!db.profil().onboardingSelesai) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish(); return
        }
        val akar = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        isi = Ui.kolom(this)
        val gulir = Ui.gulir(this, isi)
        gulir.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
        )
        akar.addView(gulir)
        akar.addView(navBawah())
        setContentView(akar)
        SyncWorker.jadwalkan(this)
    }

    override fun onResume() {
        super.onResume()
        if (::isi.isInitialized) tampilBeranda()
    }

    private fun navBawah(): LinearLayout {
        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
            elevation = Ui.dp(this@MainActivity, 6).toFloat()
        }
        nav.addView(Ui.tombolKecil(this, "Beranda") { tampilBeranda() })
        nav.addView(Ui.tombolKecil(this, "Progres") { tampilProgres() })
        nav.addView(Ui.tombolKecil(this, "+ Catat") {
            startActivity(Intent(this, AddFoodActivity::class.java))
        })
        nav.addView(Ui.tombolKecil(this, "Wawasan") { tampilWawasan() })
        nav.addView(Ui.tombolKecil(this, "Pengaturan") { tampilPengaturan() })
        return nav
    }

    private fun toast(p: String) = Toast.makeText(this, p, Toast.LENGTH_LONG).show()

    // ---------------- Beranda ----------------
    private fun tampilBeranda() {
        isi.removeAllViews()
        val p = db.profil()
        val atas = Ui.baris(this)
        atas.addView(Ui.judul(this, "PiringKu", 24f).apply {
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        atas.addView(Ui.tombolKecil(this, "Kalender") { tampilKalender() })
        atas.addView(Ui.tombolKecil(this, "Streak ${db.streak()} hari") { tampilStreak() })
        isi.addView(atas)

        // Strip tanggal 7 hari terakhir
        val strip = Ui.baris(this)
        for (mundur in 6 downTo 0) {
            val tgl = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -mundur) }
            val label = SimpleDateFormat("EEE\nd", Locale("in", "ID")).format(tgl.time)
            strip.addView(Ui.tombolKecil(this, label) {
                tanggalDipilih = tgl; tampilBeranda()
            })
        }
        isi.addView(strip)
        isi.addView(Ui.teks(this, fmtHari.format(tanggalDipilih.time), redup = true))

        // Tombol sinkron dua arah yang jelas di Beranda (permintaan Hasan 29 Des 2026).
        // Sekali tap: tarik entri masuk dari server + kirim catatan lokal, lalu refresh.
        val statusSinkron = Ui.teks(this, "", 13f, redup = true)
        lateinit var tombolSinkron: Button
        tombolSinkron = Ui.tombol(this, "Sinkronkan", utama = false) {
            tombolSinkron.isEnabled = false
            tombolSinkron.text = "Menyinkronkan..."
            statusSinkron.text = "Menghubungi server..."
            thread {
                val pesan = try { Api(db).sync(); "Sinkron berhasil" }
                    catch (e: Exception) { "Sinkron gagal: ${e.message}" }
                runOnUiThread {
                    toast(pesan)
                    tampilBeranda() // refresh: entri yang baru masuk langsung kelihatan
                }
            }
        }
        isi.addView(tombolSinkron)
        isi.addView(statusSinkron)

        // Pengingat timbang hanya di dalam aplikasi (tanpa notifikasi).
        val jatuhTempo = p.timbangTerakhir + p.intervalTimbangHari * 86400000L
        if (System.currentTimeMillis() >= jatuhTempo) {
            val kartu = Ui.kartu(this)
            kartu.addView(Ui.teks(this, "Sudah waktunya timbang (tiap ${p.intervalTimbangHari} hari)."))
            kartu.addView(Ui.tombol(this, "Input berat sekarang") { tampilProgres() })
            isi.addView(kartu)
        }

        val daftar = db.makananHari(tanggalDipilih)
        val totalKkal = daftar.sumOf { it.kkal }
        val ringBesar = RingView(this).apply {
            nilai = totalKkal; target = p.targetKkal; label = "Kalori"; satuan = "kkal"
            layoutParams = LinearLayout.LayoutParams(Ui.dp(this@MainActivity, 210), Ui.dp(this@MainActivity, 210))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        }
        isi.addView(ringBesar)
        isi.addView(Ui.teks(
            this, "Sisa ${p.targetKkal - totalKkal} kkal hari ini", 16f
        ).apply { gravity = Gravity.CENTER })

        val barisRing = Ui.baris(this)
        fun ringKecil(label: String, nilai: Int, target: Int, warna: Int): RingView =
            RingView(this).apply {
                this.nilai = nilai; this.target = target; this.label = label
                satuan = "g"; this.warna = warna
                layoutParams = LinearLayout.LayoutParams(0, Ui.dp(this@MainActivity, 110), 1f)
            }
        barisRing.addView(ringKecil("Protein", daftar.sumOf { it.protein }, p.targetProtein, Color.parseColor("#2E9E5B")))
        barisRing.addView(ringKecil("Lemak", daftar.sumOf { it.lemak }, p.targetLemak, Color.parseColor("#F2A93B")))
        barisRing.addView(ringKecil("Karbo", daftar.sumOf { it.karbo }, p.targetKarbo, Color.parseColor("#3B82C4")))
        isi.addView(barisRing)

        val barisTombol = Ui.baris(this)
        barisTombol.addView(Ui.tombolKecil(this, "Chat pelatih (Gemini)") {
            startActivity(Intent(this, ChatActivity::class.java))
        })
        barisTombol.addView(Ui.tombolKecil(this, "Wawasan Muse") { tampilWawasan() })
        isi.addView(barisTombol)

        isi.addView(Ui.judul(this, "Makanan hari ini", 18f))
        if (daftar.isEmpty()) {
            isi.addView(Ui.teks(this, "Belum ada catatan. Ketuk + Catat untuk mulai.", redup = true))
        }
        daftar.forEach { e ->
            val kartu = Ui.kartu(this)
            kartu.addView(Ui.teks(
                this,
                "${e.nama} — ${e.kkal} kkal" + if (e.menungguHitung) " (menunggu hitung)" else ""
            ))
            kartu.addView(Ui.teks(
                this,
                "${e.waktuMakan} ${fmtJam.format(e.waktu)} • ${e.porsi} • P${e.protein} L${e.lemak} K${e.karbo}",
                13f, redup = true
            ))
            kartu.setOnClickListener {
                startActivity(Intent(this, AddFoodActivity::class.java).putExtra("id", e.id))
            }
            isi.addView(kartu)
        }

        // Cache widget dari hari ini (bukan tanggal yang sedang dilihat).
        val hariIni = db.makananHari(Calendar.getInstance()).sumOf { it.kkal }
        db.cacheWidget("Sisa kalori hari ini: ${p.targetKkal - hariIni} dari ${p.targetKkal} kkal")
        PiringKuWidget.segarkan(this)
    }

    // ---------------- Kalender ----------------
    private fun tampilKalender() {
        isi.removeAllViews()
        isi.addView(Ui.judul(this, "Kalender"))
        val bulan = (tanggalDipilih.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        isi.addView(Ui.teks(this, SimpleDateFormat("MMMM yyyy", Locale("in", "ID")).format(bulan.time), redup = true))
        val adaCatatan = db.semuaMakanan().map {
            val c = Calendar.getInstance().apply { timeInMillis = it.waktu }
            "${c.get(Calendar.YEAR)}-${c.get(Calendar.DAY_OF_YEAR)}"
        }.toSet()
        var baris = Ui.baris(this)
        val jumlahHari = bulan.getActualMaximum(Calendar.DAY_OF_MONTH)
        for (hari in 1..jumlahHari) {
            val tgl = (bulan.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, hari) }
            val kunci = "${tgl.get(Calendar.YEAR)}-${tgl.get(Calendar.DAY_OF_YEAR)}"
            baris.addView(Ui.tombolKecil(this, if (kunci in adaCatatan) "$hari•" else "$hari") {
                tanggalDipilih = tgl; tampilBeranda()
            })
            if (hari % 7 == 0) { isi.addView(baris); baris = Ui.baris(this) }
        }
        isi.addView(baris)
        isi.addView(Ui.teks(this, "Tanda • = ada catatan makanan.", 13f, redup = true))
    }

    // ---------------- Streak & lencana ----------------
    private fun tampilStreak() {
        isi.removeAllViews()
        isi.addView(Ui.judul(this, "Streak & lencana"))
        isi.addView(Ui.teks(this, "Streak sekarang: ${db.streak()} hari"))
        isi.addView(Ui.teks(this, "Rekor maksimal: ${db.rekorStreak()} hari"))
        val lencana = listOf(
            1 to "Hari pertama", 3 to "3 hari beruntun", 7 to "Seminggu penuh",
            10 to "10 hari", 14 to "2 minggu", 30 to "Sebulan", 60 to "2 bulan", 100 to "100 hari"
        )
        lencana.forEach { (hari, nama) ->
            val dapat = db.rekorStreak() >= hari
            val kartu = Ui.kartu(this)
            kartu.addView(Ui.teks(this, (if (dapat) "🏅 " else "🔒 ") + nama, redup = !dapat))
            isi.addView(kartu)
        }
    }

    // ---------------- Progres ----------------
    private fun tampilProgres() {
        isi.removeAllViews()
        val p = db.profil()
        val k = Calc.hitung(p)
        isi.addView(Ui.judul(this, "Progres"))
        isi.addView(Ui.teks(this, "Berat sekarang ${p.beratKg} kg • target ${p.targetBeratKg} kg"))
        isi.addView(Ui.teks(this, "BMI ${k.bmi} • rentang sehat ${k.idealMin}-${k.idealMax} kg", redup = true))

        // Edit berat dengan slider (40-150 kg, langkah 0,1)
        val labelBerat = Ui.teks(this, "Berat baru: ${p.beratKg} kg")
        isi.addView(labelBerat)
        var beratBaru = p.beratKg
        isi.addView(SeekBar(this).apply {
            max = 1100
            progress = ((p.beratKg - 40) * 10).toInt().coerceIn(0, 1100)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: SeekBar?, prog: Int, dariPengguna: Boolean) {
                    beratBaru = 40 + prog / 10.0
                    labelBerat.text = "Berat baru: $beratBaru kg"
                }
                override fun onStartTrackingTouch(sb: SeekBar?) {}
                override fun onStopTrackingTouch(sb: SeekBar?) {}
            })
        })
        val lemakInput = Ui.input(this, "Lemak tubuh % (opsional)", angka = true)
        isi.addView(lemakInput)
        isi.addView(Ui.tombol(this, "Simpan timbangan + hitung ulang kebutuhan") {
            p.beratKg = beratBaru
            p.timbangTerakhir = System.currentTimeMillis()
            val kebutuhanBaru = Calc.hitung(p)
            Calc.terapkan(p, kebutuhanBaru)
            db.simpanProfil(p)
            db.simpanBerat(WeightEntry(
                kg = beratBaru,
                lemakTubuh = lemakInput.text.toString().replace(',', '.').toDoubleOrNull()
            ))
            SyncWorker.jadwalkan(this)
            toast("Target baru: ${kebutuhanBaru.targetKkal} kkal, protein ${kebutuhanBaru.protein} g")
            tampilProgres()
        })

        isi.addView(Ui.judul(this, "Grafik berat", 18f))
        val barisRentang = Ui.baris(this)
        listOf(30 to "30 hari", 90 to "3 bulan", 180 to "6 bulan", 36500 to "Semua").forEach { (hari, label) ->
            barisRentang.addView(Ui.tombolKecil(this, label) {
                rentangBeratHari = hari; tampilProgres()
            })
        }
        isi.addView(barisRentang)
        val batas = System.currentTimeMillis() - rentangBeratHari * 86400000L
        isi.addView(ChartView(this).apply {
            titik = db.semuaBerat().filter { it.waktu >= batas }.map { it.kg }
            label = "berat"
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 200)
            )
        })

        isi.addView(Ui.judul(this, "Kalori & makro 7 hari", 18f))
        val barisTab = Ui.baris(this)
        listOf("kkal" to "Kalori", "protein" to "Protein", "lemak" to "Lemak", "karbo" to "Karbo")
            .forEach { (kunci, label) ->
                barisTab.addView(Ui.tombolKecil(this, label) { tabMakro = kunci; tampilProgres() })
            }
        isi.addView(barisTab)
        val tujuhHari = (6 downTo 0).map { mundur ->
            val tgl = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -mundur) }
            val daftar = db.makananHari(tgl)
            when (tabMakro) {
                "protein" -> daftar.sumOf { it.protein }.toDouble()
                "lemak" -> daftar.sumOf { it.lemak }.toDouble()
                "karbo" -> daftar.sumOf { it.karbo }.toDouble()
                else -> daftar.sumOf { it.kkal }.toDouble()
            }
        }
        isi.addView(ChartView(this).apply {
            titik = tujuhHari; label = tabMakro
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@MainActivity, 200)
            )
        })
    }

    // ---------------- Wawasan Muse ----------------
    private fun tampilWawasan() {
        isi.removeAllViews()
        isi.addView(Ui.judul(this, "Wawasan Muse"))
        isi.addView(Ui.teks(
            this, "Review mingguan dari Muse, ditulis tiap kamu timbang.", 13f, redup = true
        ))
        val wadahTeks = Ui.teks(this, "Memuat...")
        isi.addView(wadahTeks)
        thread {
            val hasil = try {
                val insight = Api(db).insight()
                if (insight == null) "Belum ada wawasan. Wawasan pertama ditulis Muse sesudah timbangan mingguan pertamamu."
                else insight.optString("teks") + "\n\n— Muse, " + insight.optString("tanggal")
            } catch (e: Exception) {
                "Belum bisa memuat wawasan: ${e.message}"
            }
            runOnUiThread { wadahTeks.text = hasil }
        }
    }

    // ---------------- Pengaturan ----------------
    private fun tampilPengaturan() {
        isi.removeAllViews()
        val p = db.profil()
        isi.addView(Ui.judul(this, "Pengaturan"))

        isi.addView(Ui.judul(this, "Profil", 18f))
        val nama = Ui.input(this, "Nama", p.nama)
        val umur = Ui.input(this, "Umur", p.umur.toString(), angka = true)
        val tinggi = Ui.input(this, "Tinggi cm", p.tinggiCm.toString(), angka = true)
        val targetBerat = Ui.input(this, "Target berat kg", p.targetBeratKg.toString(), angka = true)
        listOf(nama, umur, tinggi, targetBerat).forEach { isi.addView(it) }

        isi.addView(Ui.judul(this, "Target harian (manual)", 18f))
        val tKkal = Ui.input(this, "Target kalori", p.targetKkal.toString(), angka = true)
        val tProtein = Ui.input(this, "Target protein g", p.targetProtein.toString(), angka = true)
        val tLemak = Ui.input(this, "Target lemak g", p.targetLemak.toString(), angka = true)
        val tKarbo = Ui.input(this, "Target karbo g", p.targetKarbo.toString(), angka = true)
        listOf(tKkal, tProtein, tLemak, tKarbo).forEach { isi.addView(it) }

        isi.addView(Ui.judul(this, "Interval timbang", 18f))
        val barisInterval = Ui.baris(this)
        listOf(7, 14, 30).forEach { hari ->
            barisInterval.addView(Ui.tombolKecil(this, "$hari hari") {
                p.intervalTimbangHari = hari; db.simpanProfil(p); toast("Interval timbang: $hari hari")
            })
        }
        isi.addView(barisInterval)
        isi.addView(Ui.teks(this, "Sekarang: tiap ${p.intervalTimbangHari} hari (default 7).", redup = true))

        isi.addView(Ui.judul(this, "Waktu makan", 18f))
        val waktuMakan = Ui.input(
            this, "Pisahkan dengan koma", p.waktuMakan.joinToString(", ")
        )
        isi.addView(waktuMakan)

        isi.addView(Ui.judul(this, "Server PiringKu (Cloudflare Worker)", 18f))
        val server = Ui.input(this, "https://piringku.<subdomain>.workers.dev", db.serverUrl)
        val token = Ui.input(this, "Token perangkat (DEVICE_TOKEN)", db.deviceToken)
        isi.addView(server); isi.addView(token)

        isi.addView(Ui.tombol(this, "Simpan pengaturan") {
            p.nama = nama.text.toString().trim()
            p.umur = umur.text.toString().toIntOrNull() ?: p.umur
            p.tinggiCm = tinggi.text.toString().replace(',', '.').toDoubleOrNull() ?: p.tinggiCm
            p.targetBeratKg = targetBerat.text.toString().replace(',', '.').toDoubleOrNull() ?: p.targetBeratKg
            p.targetKkal = tKkal.text.toString().toIntOrNull() ?: p.targetKkal
            p.targetProtein = tProtein.text.toString().toIntOrNull() ?: p.targetProtein
            p.targetLemak = tLemak.text.toString().toIntOrNull() ?: p.targetLemak
            p.targetKarbo = tKarbo.text.toString().toIntOrNull() ?: p.targetKarbo
            p.waktuMakan = waktuMakan.text.toString().split(",").map { it.trim() }.filter { it.isNotBlank() }
            db.simpanProfil(p)
            db.serverUrl = server.text.toString()
            db.deviceToken = token.text.toString()
            SyncWorker.jadwalkan(this)
            toast("Pengaturan tersimpan")
            tampilBeranda()
        })
        isi.addView(Ui.tombol(this, "Sinkron sekarang", utama = false) {
            thread {
                val pesan = try { Api(db).sync(); "Sinkron berhasil" }
                catch (e: Exception) { "Sinkron gagal: ${e.message}" }
                runOnUiThread { toast(pesan) }
            }
        })
        isi.addView(Ui.tombol(this, "Ulangi konsultasi awal", utama = false) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        })
        isi.addView(Ui.teks(
            this,
            "PiringKu v1.1 — aplikasi pribadi. Tanpa pengingat, tanpa kunci, tanpa Health Connect.",
            12f, redup = true
        ).apply { setTextColor(ContextCompat.getColor(this@MainActivity, R.color.teks_redup)) })
    }
}
