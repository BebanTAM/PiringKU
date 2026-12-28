package id.piringku.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget layar utama: sisa kalori hari ini (dari cache yang diperbarui aplikasi). */
class PiringKuWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, manager: AppWidgetManager, ids: IntArray) {
        val teks = Db(ctx).teksWidget()
        ids.forEach { id ->
            val views = RemoteViews(ctx.packageName, R.layout.widget_piringku)
            views.setTextViewText(R.id.widget_teks, teks)
            val intent = Intent(ctx, MainActivity::class.java)
            val pi = PendingIntent.getActivity(
                ctx, 0, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_teks, pi)
            manager.updateAppWidget(id, views)
        }
    }

    companion object {
        fun segarkan(ctx: Context) {
            val manager = AppWidgetManager.getInstance(ctx)
            val ids = manager.getAppWidgetIds(ComponentName(ctx, PiringKuWidget::class.java))
            if (ids.isNotEmpty()) PiringKuWidget().onUpdate(ctx, manager, ids)
        }
    }
}
