package id.piringku.app

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters

/** Antre offline: catatan yang belum terhitung/terkirim diproses saat internet kembali. */
class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val db = Db(applicationContext)
        val api = Api(db)
        return try {
            db.menungguHitung().forEach { e ->
                api.analyze(e)
                e.tersinkron = false
                db.simpanMakanan(e)
            }
            api.sync()
            Result.success()
        } catch (ex: Exception) {
            Result.retry()
        }
    }

    companion object {
        fun jadwalkan(ctx: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(
                    Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
                )
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork(
                "piringku-sync", ExistingWorkPolicy.APPEND_OR_REPLACE, req
            )
        }
    }
}
