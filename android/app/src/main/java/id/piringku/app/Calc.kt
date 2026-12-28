package id.piringku.app

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/** Rumus kebutuhan yang sama persis dengan Worker (Mifflin-St Jeor).
 *  Dipakai sebagai cadangan offline; angka target tidak pernah ditebak AI. */
object Calc {
    fun hitung(p: Profile): Kebutuhan {
        val pria = p.jenisKelamin.lowercase().startsWith("p")
        val bmr = (10 * p.beratKg + 6.25 * p.tinggiCm - 5 * p.umur + if (pria) 5 else -161).roundToInt()
        val faktor = when (p.aktivitas) {
            "jarang" -> 1.2
            "ringan" -> 1.375
            "berdiri" -> 1.5
            "aktif" -> 1.65
            "sangat_aktif" -> 1.8
            else -> 1.375
        }
        val tdee = (bmr * faktor).roundToInt()
        var target = tdee
        if (p.targetBeratKg < p.beratKg - 0.5) target = tdee - min(500, (tdee * 0.25).roundToInt())
        else if (p.targetBeratKg > p.beratKg + 0.5) target = tdee + 300
        target = max(target, if (pria) 1500 else 1200)
        val protein = (min(p.beratKg, p.targetBeratKg) * 1.8).roundToInt()
        val lemak = (target * 0.25 / 9).roundToInt()
        val karbo = max(0, (target - protein * 4 - lemak * 9) / 4)
        val m = p.tinggiCm / 100.0
        return Kebutuhan(
            bmr, tdee, target, protein, lemak, karbo,
            (p.beratKg / m.pow(2) * 10).roundToInt() / 10.0,
            (18.5 * m.pow(2) * 10).roundToInt() / 10.0,
            (24.9 * m.pow(2) * 10).roundToInt() / 10.0
        )
    }

    fun terapkan(p: Profile, k: Kebutuhan) {
        p.targetKkal = k.targetKkal; p.targetProtein = k.protein
        p.targetLemak = k.lemak; p.targetKarbo = k.karbo
    }
}
