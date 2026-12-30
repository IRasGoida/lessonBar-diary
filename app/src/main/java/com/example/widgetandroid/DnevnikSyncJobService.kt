package com.example.widgetandroid

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.util.concurrent.Executors

class DnevnikSyncJobService : JobService() {

    private val executor = Executors.newSingleThreadExecutor()

    override fun onStartJob(params: JobParameters): Boolean {
        val appCtx = applicationContext
        executor.execute {
            val ok = runCatching {
                DnevnikRepository.syncBackgroundBlocking(appCtx)
            }.getOrDefault(false)
            jobFinished(params, !ok)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean = true

    companion object {
        private const val JOB_ID = 4401

        fun schedule(context: Context) {
            runCatching {
                val appCtx = context.applicationContext
                if (!DnevnikRepository.isLoggedIn(appCtx)) return
                val scheduler = appCtx.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                    ?: return
                if (scheduler.allPendingJobs.any { it.id == JOB_ID }) return

                val component = ComponentName(appCtx, DnevnikSyncJobService::class.java)
                val job = JobInfo.Builder(JOB_ID, component)
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(45 * 60_000L)
                    .setPersisted(true)
                    .build()
                scheduler.schedule(job)
            }
        }

        fun cancel(context: Context) {
            runCatching {
                val scheduler = context.applicationContext
                    .getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler
                    ?: return
                scheduler.cancel(JOB_ID)
            }
        }
    }
}