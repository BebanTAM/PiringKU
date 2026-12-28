package id.piringku.app

import org.json.JSONObject
import java.util.UUID

data class FoodEntry(
    var id: String = UUID.randomUUID().toString(),
    var nama: String = "",
    var kkal: Int = 0,
    var protein: Int = 0,
    var lemak: Int = 0,
    var karbo: Int = 0,
    var porsi: String = "1 porsi",
    var waktuMakan: String = "Makan siang",
    var waktu: Long = System.currentTimeMillis(), // jam makan sebenarnya (bisa dimundurkan)
    var keterangan: String = "",
    var komentar: String = "",
    var favorit: Boolean = false,
    var fotoBase64: String? = null, // foto kompres JPEG base64
    var menungguHitung: Boolean = false, // antre offline: belum dihitung Gemini
    var teksMentah: String = "", // untuk antre hitung ulang
    var tersinkron: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("nama", nama); put("kkal", kkal); put("protein", protein)
        put("lemak", lemak); put("karbo", karbo); put("porsi", porsi)
        put("waktuMakan", waktuMakan); put("waktu", waktu); put("keterangan", keterangan)
        put("komentar", komentar); put("favorit", favorit)
    }

    companion object {
        /** Cermin toJson; dipakai sinkron dua arah untuk entri dari server/chat Muse. */
        fun fromJson(o: JSONObject): FoodEntry = FoodEntry().apply {
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
            nama = o.optString("nama"); kkal = o.optInt("kkal"); protein = o.optInt("protein")
            lemak = o.optInt("lemak"); karbo = o.optInt("karbo")
            porsi = o.optString("porsi", "1 porsi")
            waktuMakan = o.optString("waktuMakan", "Makan siang")
            waktu = o.optLong("waktu", System.currentTimeMillis())
            keterangan = o.optString("keterangan"); komentar = o.optString("komentar")
            favorit = o.optBoolean("favorit", false)
            // Entri dari server dianggap sudah tersinkron; foto tidak ikut di JSON ini.
            tersinkron = true
        }
    }
}

data class WeightEntry(
    var id: String = UUID.randomUUID().toString(),
    var kg: Double = 0.0,
    var lemakTubuh: Double? = null,
    var waktu: Long = System.currentTimeMillis()
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id); put("kg", kg); put("lemakTubuh", lemakTubuh ?: JSONObject.NULL); put("waktu", waktu)
    }

    companion object {
        /** Cermin toJson; dipakai sinkron dua arah untuk data berat dari server. */
        fun fromJson(o: JSONObject): WeightEntry = WeightEntry().apply {
            id = o.optString("id").ifBlank { UUID.randomUUID().toString() }
            kg = o.optDouble("kg")
            lemakTubuh = if (!o.has("lemakTubuh") || o.isNull("lemakTubuh")) null
                else o.optDouble("lemakTubuh")
            waktu = o.optLong("waktu", System.currentTimeMillis())
        }
    }
}

data class Profile(
    var nama: String = "",
    var jenisKelamin: String = "pria",
    var umur: Int = 24,
    var tinggiCm: Double = 172.0,
    var beratKg: Double = 88.0,
    var targetBeratKg: Double = 75.0,
    var aktivitas: String = "berdiri",
    var jamKerja: String = "",
    var olahraga: String = "",
    var polaMakan: String = "",
    var riwayatDiet: String = "",
    var kondisiKesehatan: String = "",
    var minumanJajan: String = "",
    var intervalTimbangHari: Int = 7,
    var targetKkal: Int = 2200,
    var targetProtein: Int = 140,
    var targetLemak: Int = 61,
    var targetKarbo: Int = 275,
    var waktuMakan: List<String> = listOf(
        "Sarapan", "Camilan pagi", "Makan siang", "Camilan sore", "Makan malam", "Camilan malam"
    ),
    var timbangTerakhir: Long = 0L,
    var onboardingSelesai: Boolean = false
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("nama", nama); put("jenisKelamin", jenisKelamin); put("umur", umur)
        put("tinggiCm", tinggiCm); put("beratKg", beratKg); put("targetBeratKg", targetBeratKg)
        put("aktivitas", aktivitas); put("jamKerja", jamKerja); put("olahraga", olahraga)
        put("polaMakan", polaMakan); put("riwayatDiet", riwayatDiet)
        put("kondisiKesehatan", kondisiKesehatan); put("minumanJajan", minumanJajan)
        put("intervalTimbangHari", intervalTimbangHari); put("targetKkal", targetKkal)
        put("targetProtein", targetProtein); put("targetLemak", targetLemak); put("targetKarbo", targetKarbo)
    }

    companion object {
        fun fromJson(o: JSONObject): Profile = Profile().apply {
            nama = o.optString("nama"); jenisKelamin = o.optString("jenisKelamin", "pria")
            umur = o.optInt("umur", 24); tinggiCm = o.optDouble("tinggiCm", 172.0)
            beratKg = o.optDouble("beratKg", 88.0); targetBeratKg = o.optDouble("targetBeratKg", 75.0)
            aktivitas = o.optString("aktivitas", "berdiri"); jamKerja = o.optString("jamKerja")
            olahraga = o.optString("olahraga"); polaMakan = o.optString("polaMakan")
            riwayatDiet = o.optString("riwayatDiet"); kondisiKesehatan = o.optString("kondisiKesehatan")
            minumanJajan = o.optString("minumanJajan")
            intervalTimbangHari = o.optInt("intervalTimbangHari", 7)
            targetKkal = o.optInt("targetKkal", 2200); targetProtein = o.optInt("targetProtein", 140)
            targetLemak = o.optInt("targetLemak", 61); targetKarbo = o.optInt("targetKarbo", 275)
        }
    }
}

data class Kebutuhan(
    val bmr: Int, val tdee: Int, val targetKkal: Int,
    val protein: Int, val lemak: Int, val karbo: Int,
    val bmi: Double, val idealMin: Double, val idealMax: Double
)
