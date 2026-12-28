package id.piringku.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import androidx.core.content.ContextCompat
import kotlin.math.max

/** Ring progres kalori/makro. */
class RingView(ctx: Context) : View(ctx) {
    var nilai: Int = 0
    var target: Int = 1
    var label: String = ""
    var satuan: String = "kkal"
    var warna: Int = ContextCompat.getColor(ctx, R.color.hijau)

    private val catLatar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#DCEFE2")
    }
    private val catIsi = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND
    }
    private val catTeks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = ContextCompat.getColor(ctx, R.color.teks)
    }
    private val catKecil = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER; color = ContextCompat.getColor(ctx, R.color.teks_redup)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val tebal = width * 0.09f
        catLatar.strokeWidth = tebal; catIsi.strokeWidth = tebal; catIsi.color = warna
        val r = RectF(tebal, tebal, width - tebal, height - tebal)
        canvas.drawArc(r, -90f, 360f, false, catLatar)
        val porsi = if (target > 0) (nilai.toFloat() / target).coerceIn(0f, 1f) else 0f
        canvas.drawArc(r, -90f, 360f * porsi, false, catIsi)
        catTeks.textSize = width * 0.17f
        catTeks.isFakeBoldText = true
        canvas.drawText("$nilai", width / 2f, height / 2f, catTeks)
        catKecil.textSize = width * 0.085f
        canvas.drawText("/ $target $satuan", width / 2f, height / 2f + width * 0.14f, catKecil)
        canvas.drawText(label, width / 2f, height / 2f + width * 0.26f, catKecil)
    }
}

/** Grafik garis sederhana (berat / kalori / makro). */
class ChartView(ctx: Context) : View(ctx) {
    var titik: List<Double> = emptyList()
    var label: String = ""

    private val catGaris = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 5f
        color = ContextCompat.getColor(ctx, R.color.hijau)
    }
    private val catTitik = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ContextCompat.getColor(ctx, R.color.hijau_gelap)
    }
    private val catTeks = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 30f; color = ContextCompat.getColor(ctx, R.color.teks_redup)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (titik.size < 2) {
            canvas.drawText("Belum cukup data untuk grafik $label", 16f, height / 2f, catTeks)
            return
        }
        val min = titik.min(); val maks = titik.max()
        val rentang = max(1.0, maks - min)
        val padX = 32f; val padY = 44f
        val langkahX = (width - padX * 2) / (titik.size - 1)
        var x0 = padX; var y0 = 0f
        titik.forEachIndexed { i, v ->
            val x = padX + langkahX * i
            val y = (height - padY - (v - min) / rentang * (height - padY * 2)).toFloat()
            if (i > 0) canvas.drawLine(x0, y0, x, y, catGaris)
            canvas.drawCircle(x, y, 7f, catTitik)
            x0 = x; y0 = y
        }
        canvas.drawText("maks ${format(maks)}", padX, 34f, catTeks)
        canvas.drawText("min ${format(min)}", padX, height - 10f, catTeks)
        canvas.drawText("terakhir ${format(titik.last())}", width - padX - 220f, 34f, catTeks)
    }

    private fun format(v: Double): String =
        if (v % 1.0 == 0.0) v.toInt().toString() else String.format("%.1f", v)
}
