package com.owly.kids

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters

/**
 * Backup periodic job (every ~15 min). It makes sure the foreground service is
 * running (in case the OS killed it) and also runs one sync itself.
 */
class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val ctx = applicationContext
        if (!ChildApi.isBound(ctx)) return Result.success()
        try { OwlySyncService.start(ctx, fromBackground = true) } catch (e: Exception) {}
        try { Syncer.run(ctx) } catch (e: Exception) {}
        return Result.success()
    }
}
