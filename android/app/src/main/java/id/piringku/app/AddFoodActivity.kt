package id.piringku.app

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import android.util.Base64
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.exifinterface.media.ExifInterface
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import kotlin.concurrent.thread
import kotlin.math.max

/** Tambah makanan: foto (kamera/galeri, catat menyusul), teks, favorit, riwayat,
 *  barcode + foto label opsional. Hasil AI bisa diedit semua sebelum disimpan. */
class AddFoodActivity : AppCompatActivity() {
    private lateinit var db: Db
    private lateinit var wadah: LinearLayout
    private var entri = FoodEntry()
    private var modeFoto = "foto" // foto | label | barcode
    private val fmt = SimpleDateFormat("EEE, d MMM yyyy HH:mm", Locale("in", "ID"))

    private val ambilFotoKamera =
        registerForActivityResult(ActivityResultContracts.TakePicturePreview()) { bmp ->
            if (bmp != null) fotoDipilih(bmp, System.currentTimeMillis())
        }
    private val ambilFotoGaleri =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            if (uri != null) {
                val bmp = contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                if (bmp != null) fotoDipilih(bmp, waktuExif(uri))
                else toast("Foto tidak bisa dibaca")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = Db(this)
        wadah = Ui.kolom(this)
        setContentView(Ui.gulir(this, wadah))
        // Edit catatan lama bila id dikirim dari beranda.
        val idEdit = intent.getStringExtra("id")
        val lama = db.semuaMakanan().firstOrNull { it.id == idEdit }
        if (lama != null) { entri = lama; tampilDetail() } else tampilPilihan()
    }

    private fun toast(pesan: String) = Toast.makeText(this, pesan, Toast.LENGTH_LONG).show()

    private fun tampilPilihan() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Tambah makanan"))
        wadah.addView(Ui.tombol(this, "Foto makanan (kamera)") {
            modeFoto = "foto"; ambilFotoKamera.launch(null)
        })
        wadah.addView(Ui.tombol(this, "Foto dari galeri (catat menyusul)") {
            modeFoto = "foto"; ambilFotoGaleri.launch("image/*")
        })
        wadah.addView(Ui.tombol(this, "Tulis teks menu", utama = false) { tampilTeks() })
        wadah.addView(Ui.tombol(this, "Dari favorit", utama = false) { tampilDaftar(db.favorit(), "Favorit") })
        wadah.addView(Ui.tombol(this, "Dari riwayat", utama = false) { tampilDaftar(db.semuaMakanan().take(30), "Riwayat") })
        wadah.addView(Ui.teks(this, "Opsional untuk makanan kemasan:", redup = true))
        wadah.addView(Ui.tombol(this, "Scan barcode (foto kemasan)", utama = false) {
            modeFoto = "barcode"; ambilFotoKamera.launch(null)
        })
        wadah.addView(Ui.tombol(this, "Foto label nilai gizi", utama = false) {
            modeFoto = "label"; ambilFotoKamera.launch(null)
        })
    }

    private fun tampilTeks() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Tulis menu"))
        val input = Ui.input(this, "Mis. nasi uduk + ayam goreng + teh tawar")
        wadah.addView(input)
        wadah.addView(Ui.tombol(this, "Lanjut") {
            entri = FoodEntry(teksMentah = input.text.toString().trim(), nama = input.text.toString().trim())
            tampilKeterangan()
        })
        wadah.addView(Ui.tombol(this, "Kembali", utama = false) { tampilPilihan() })
    }

    private fun tampilDaftar(daftar: List<FoodEntry>, judul: String) {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, judul))
        if (daftar.isEmpty()) wadah.addView(Ui.teks(this, "Belum ada isinya.", redup = true))
        daftar.forEach { lama ->
            wadah.addView(Ui.tombol(
                this, "${lama.nama} — ${lama.kkal} kkal (P${lama.protein} L${lama.lemak} K${lama.karbo})",
                utama = false
            ) {
                entri = lama.copy(
                    id = java.util.UUID.randomUUID().toString(),
                    waktu = System.currentTimeMillis(), tersinkron = false
                )
                tampilDetail()
            })
        }
        wadah.addView(Ui.tombol(this, "Kembali", utama = false) { tampilPilihan() })
    }

    /** Jam foto diambil dari EXIF bila ada — kunci fitur catat menyusul. */
    private fun waktuExif(uri: Uri): Long {
        return try {
            contentResolver.openInputStream(uri)?.use { stream ->
                val exif = ExifInterface(stream)
                val t = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                if (t != null) {
                    SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(t)?.time
                        ?: System.currentTimeMillis()
                } else System.currentTimeMillis()
            } ?: System.currentTimeMillis()
        } catch (e: Exception) { System.currentTimeMillis() }
    }

    private fun fotoDipilih(bmp: Bitmap, waktuFoto: Long) {
        val kompres = kompres(bmp)
        entri = FoodEntry(
            fotoBase64 = Base64.encodeToString(kompres, Base64.NO_WRAP),
            waktu = waktuFoto
        )
        if (modeFoto == "barcode") {
            BarcodeScanning.getClient().process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { hasil ->
                    val kode = hasil.firstOrNull()?.rawValue
                    if (kode != null) {
                        entri.teksMentah = "Produk barcode $kode"
                        toast("Barcode terbaca: $kode")
                    } else toast("Barcode tidak terbaca, foto tetap dihitung sebagai foto makanan")
                    tampilKeterangan()
                }
                .addOnFailureListener { tampilKeterangan() }
        } else tampilKeterangan()
    }

    /** Kompres ke maks 1280px, JPEG 80 — target ~200-400 KB. */
    private fun kompres(bmp: Bitmap): ByteArray {
        val skala = max(bmp.width, bmp.height).let { if (it > 1280) 1280f / it else 1f }
        val kecil = if (skala < 1f) Bitmap.createScaledBitmap(
            bmp, (bmp.width * skala).toInt(), (bmp.height * skala).toInt(), true
        ) else bmp
        return ByteArrayOutputStream().also { kecil.compress(Bitmap.CompressFormat.JPEG, 80, it) }
            .toByteArray()
    }

    /** Keterangan tambahan + waktu makan + jam makan sebelum dihitung. */
    private fun tampilKeterangan() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Sebelum dihitung"))
        entri.fotoBase64?.let { b64 ->
            val bytes = Base64.decode(b64, Base64.NO_WRAP)
            val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            wadah.addView(ImageView(this).apply {
                setImageBitmap(bmp); adjustViewBounds = true
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this@AddFoodActivity, 220)
                )
            })
        }
        val keterangan = Ui.input(this, "Keterangan (opsional): nasi setengah, teh tawar, sambal dikit", entri.keterangan)
        wadah.addView(keterangan)
        wadah.addView(Ui.teks(this, "Waktu makan:", redup = true))
        val barisWaktu = Ui.baris(this)
        db.profil().waktuMakan.forEach { wm ->
            barisWaktu.addView(Ui.tombolKecil(this, wm) {
                entri.waktuMakan = wm; toast("Waktu makan: $wm")
            })
        }
        wadah.addView(barisWaktu)
        val labelJam = Ui.teks(this, "Jam makan: ${fmt.format(entri.waktu)}")
        wadah.addView(labelJam)
        wadah.addView(Ui.tombol(this, "Ubah tanggal/jam makan", utama = false) {
            pilihTanggalJam { labelJam.text = "Jam makan: ${fmt.format(entri.waktu)}" }
        })
        wadah.addView(Ui.tombol(this, "Hitung dengan Gemini") {
            entri.keterangan = keterangan.text.toString().trim()
            hitung()
        })
        wadah.addView(Ui.tombol(this, "Simpan dulu, hitung nanti (offline)", utama = false) {
            entri.keterangan = keterangan.text.toString().trim()
            entri.menungguHitung = true
            if (entri.nama.isBlank()) entri.nama = entri.teksMentah.ifBlank { "Makanan (menunggu hitung)" }
            db.simpanMakanan(entri)
            SyncWorker.jadwalkan(this)
            toast("Tersimpan, akan dihitung saat online")
            finish()
        })
    }

    private fun pilihTanggalJam(selesai: () -> Unit) {
        val c = Calendar.getInstance().apply { timeInMillis = entri.waktu }
        DatePickerDialog(this, { _, thn, bln, tgl ->
            TimePickerDialog(this, { _, jam, menit ->
                c.set(thn, bln, tgl, jam, menit)
                entri.waktu = c.timeInMillis
                selesai()
            }, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE), true).show()
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun hitung() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Gemini sedang menghitung..."))
        thread {
            try {
                Api(db).analyze(entri, mode = if (modeFoto == "label") "label" else "foto")
                runOnUiThread { tampilDetail() }
            } catch (e: Exception) {
                runOnUiThread {
                    toast("Gagal menghitung: ${e.message}. Catatan disimpan sebagai antrean.")
                    entri.menungguHitung = true
                    if (entri.nama.isBlank()) entri.nama = entri.teksMentah.ifBlank { "Makanan (menunggu hitung)" }
                    db.simpanMakanan(entri)
                    SyncWorker.jadwalkan(this)
                    finish()
                }
            }
        }
    }

    /** Detail analisis + komentar AI + edit semua. */
    private fun tampilDetail() {
        wadah.removeAllViews()
        wadah.addView(Ui.judul(this, "Detail analisis"))
        val nama = Ui.input(this, "Nama makanan", entri.nama)
        val porsi = Ui.input(this, "Porsi", entri.porsi)
        val kkal = Ui.input(this, "Kalori (kkal)", entri.kkal.toString(), angka = true)
        val protein = Ui.input(this, "Protein (g)", entri.protein.toString(), angka = true)
        val lemak = Ui.input(this, "Lemak (g)", entri.lemak.toString(), angka = true)
        val karbo = Ui.input(this, "Karbohidrat (g)", entri.karbo.toString(), angka = true)
        listOf(nama, porsi, kkal, protein, lemak, karbo).forEach { wadah.addView(it) }
        if (entri.komentar.isNotBlank()) {
            val kartu = Ui.kartu(this)
            kartu.addView(Ui.teks(this, "Komentar Gemini", redup = true))
            kartu.addView(Ui.teks(this, entri.komentar))
            wadah.addView(kartu)
        }
        wadah.addView(Ui.teks(this, "${entri.waktuMakan} • ${fmt.format(entri.waktu)}", redup = true))
        fun baca() {
            entri.nama = nama.text.toString().trim()
            entri.porsi = porsi.text.toString().trim()
            entri.kkal = kkal.text.toString().toIntOrNull() ?: 0
            entri.protein = protein.text.toString().toIntOrNull() ?: 0
            entri.lemak = lemak.text.toString().toIntOrNull() ?: 0
            entri.karbo = karbo.text.toString().toIntOrNull() ?: 0
            entri.tersinkron = false
        }
        wadah.addView(Ui.tombol(this, "Simpan catatan") {
            baca(); db.simpanMakanan(entri); SyncWorker.jadwalkan(this); finish()
        })
        wadah.addView(Ui.tombol(
            this, if (entri.favorit) "Hapus dari favorit" else "Jadikan favorit", utama = false
        ) {
            baca(); entri.favorit = !entri.favorit; db.simpanMakanan(entri); tampilDetail()
        })
        wadah.addView(Ui.tombol(this, "Hitung ulang dengan Gemini", utama = false) {
            baca(); hitung()
        })
        wadah.addView(Ui.tombol(this, "Hapus catatan", utama = false) {
            db.hapusMakanan(entri.id); SyncWorker.jadwalkan(this); finish()
        })
    }
}
