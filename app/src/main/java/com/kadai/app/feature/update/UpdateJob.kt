package com.kadai.app.feature.update

import android.annotation.SuppressLint
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.kadai.app.BuildConfig
import com.kadai.app.MainActivity
import com.kadai.app.R
import com.kadai.app.inLanguage
import com.kadai.app.kadai
import java.io.IOException
import kotlin.concurrent.thread

private const val CHANNEL = "app_updates"
private const val NOTE = 7320
private const val JOB = 7321
private const val EVERY_MS = 6 * 60 * 60_000L

/** Looks for a new version every few hours, also with the app closed, and says so once per version. Android picks the moment, to save battery. */
class UpdateJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        thread {
            try { check() } catch (_: IOException) { /* Offline: next time. */ }
            jobFinished(params, false)
        }
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    private fun check() {
        val version = latestVersion() ?: return
        if (!isNewer(version, BuildConfig.VERSION_NAME) || kadai.prefs.updateTold == version) return
        val news = newsOf(version, kadai.prefs.language).joinToString("\n") { "• $it" }
        if (say(R.string.update_ready, news.ifEmpty { null })) kadai.prefs.updateTold = version
    }

    companion object {
        /** Asking again is harmless: a job already waiting keeps its time. */
        fun schedule(context: Context) {
            val jobs = context.getSystemService(JobScheduler::class.java)
            if (jobs.getPendingJob(JOB) != null) return
            jobs.schedule(JobInfo.Builder(JOB, ComponentName(context, UpdateJob::class.java)).setPeriodic(EVERY_MS).setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build())
        }
    }
}

/** Just updated: Android closed the app for it, so offer the way back in. */
class Updated : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        UpdateJob.schedule(context)
        context.say(R.string.update_done, null)
    }
}

/** False when the owner did not allow notifications. */
@SuppressLint("MissingPermission")
private fun Context.say(title: Int, text: String?): Boolean {
    val words = inLanguage(kadai.prefs.language)
    val notes = NotificationManagerCompat.from(this)
    getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, words.getString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT))
    if (!notes.areNotificationsEnabled()) return false
    val body = text ?: words.getString(R.string.update_open)
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    notes.notify(NOTE, NotificationCompat.Builder(this, CHANNEL).setSmallIcon(R.drawable.ic_front).setContentTitle(words.getString(title)).setContentText(body.lineSequence().first())
        .setStyle(NotificationCompat.BigTextStyle().bigText(body)).setAutoCancel(true).setContentIntent(open).build())
    return true
}
