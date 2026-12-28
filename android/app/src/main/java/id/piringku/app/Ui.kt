package id.piringku.app

import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat

/** Pembantu UI programatik (Views) — dipilih supaya andal ditulis tanpa IDE/preview. */
object Ui {
    fun dp(ctx: Context, v: Int): Int = (v * ctx.resources.displayMetrics.density).toInt()

    fun kolom(ctx: Context, padding: Int = 16): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(ctx, padding), dp(ctx, padding), dp(ctx, padding), dp(ctx, padding))
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    fun baris(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    fun gulir(ctx: Context, isi: View): ScrollView = ScrollView(ctx).apply {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        addView(isi)
    }

    fun judul(ctx: Context, teks: String, ukuran: Float = 22f): TextView = TextView(ctx).apply {
        text = teks; textSize = ukuran; typeface = Typeface.DEFAULT_BOLD
        setTextColor(ContextCompat.getColor(ctx, R.color.teks))
        setPadding(0, dp(ctx, 8), 0, dp(ctx, 8))
    }

    fun teks(ctx: Context, teks: String, ukuran: Float = 15f, redup: Boolean = false): TextView =
        TextView(ctx).apply {
            text = teks; textSize = ukuran
            setTextColor(ContextCompat.getColor(ctx, if (redup) R.color.teks_redup else R.color.teks))
            setPadding(0, dp(ctx, 4), 0, dp(ctx, 4))
        }

    fun tombol(ctx: Context, teks: String, utama: Boolean = true, klik: () -> Unit): Button =
        Button(ctx).apply {
            text = teks
            if (utama) {
                setBackgroundColor(ContextCompat.getColor(ctx, R.color.hijau))
                setTextColor(Color.WHITE)
            } else {
                setBackgroundColor(ContextCompat.getColor(ctx, R.color.hijau_muda))
                setTextColor(ContextCompat.getColor(ctx, R.color.hijau_gelap))
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(ctx, 6), 0, dp(ctx, 6)) }
            setOnClickListener { klik() }
        }

    fun tombolKecil(ctx: Context, teks: String, klik: () -> Unit): Button = Button(ctx).apply {
        text = teks; textSize = 13f
        setBackgroundColor(ContextCompat.getColor(ctx, R.color.hijau_muda))
        setTextColor(ContextCompat.getColor(ctx, R.color.hijau_gelap))
        layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { setMargins(dp(ctx, 3), dp(ctx, 4), dp(ctx, 3), dp(ctx, 4)) }
        setOnClickListener { klik() }
    }

    fun input(ctx: Context, petunjuk: String, awal: String = "", angka: Boolean = false): EditText =
        EditText(ctx).apply {
            hint = petunjuk; setText(awal); textSize = 16f
            if (angka) inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(ctx, 4), 0, dp(ctx, 4)) }
        }

    fun kartu(ctx: Context): LinearLayout = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setBackgroundColor(Color.WHITE)
        setPadding(dp(ctx, 14), dp(ctx, 10), dp(ctx, 14), dp(ctx, 10))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(ctx, 6), 0, dp(ctx, 6)) }
        elevation = dp(ctx, 2).toFloat()
    }
}
