package de.teutonstudio.zentralbank.netzwerk

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.*
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.PersistableBundle
import androidx.core.app.NotificationCompat
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.R
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow

// Die sichtbare Übersicht und ein geöffnetes Wartebrett reagieren auf Zugmeldungen.
internal val zeitspielHinweise = MutableSharedFlow<String>(extraBufferCapacity = 32,
    onBufferOverflow = BufferOverflow.DROP_OLDEST)

internal fun Context.zeitArchiv(): ZeitArchiv {
    val adresse = BuildConfig.ZEITSPIEL_WORKER
    return ZeitArchiv(File(noBackupFilesDir,"zeitspiel/${java.net.URI(adresse).authority}"),ZeitHttp(adresse))
}

// Android 12 hat keinen Systemdialog für Push. Die Registrierung bleibt freiwillig.
internal fun Context.zugmeldungenAktivieren() {
    getSharedPreferences("zeitspiel", Context.MODE_PRIVATE).edit().putBoolean("zugmeldungen", true).apply()
}

internal fun Context.benachrichtigungenErlaubt(): Boolean {
    val freigegeben = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    } else {
        getSharedPreferences("zeitspiel", Context.MODE_PRIVATE).getBoolean("zugmeldungen", false)
    }
    return freigegeben && getSystemService(NotificationManager::class.java).areNotificationsEnabled()
}

internal fun Context.zeitToken(): String? =
    if (benachrichtigungenErlaubt()) ZeitPushDienst.token(this) else ""

internal fun Context.zeitHinweis(id: String, revision: Long) {
    if (BuildConfig.ZEITSPIEL_WORKER.isBlank()) return
    val eintrag = zeitArchiv().liste().find { it.id == id } ?: return
    if (eintrag.revision >= revision) return
    if ((eintrag.vorschau?.revision ?: -1) < revision) zeitspielHinweise.tryEmit(id)
    if (!benachrichtigungenErlaubt()) return
    val manager = getSystemService(NotificationManager::class.java)
    val kanal = "zeitspiel"
    manager.createNotificationChannel(NotificationChannel(kanal,"Dein Spielzug",NotificationManager.IMPORTANCE_HIGH))
    val ziel = Intent(this,ZeitspielActivity::class.java).setIdentifier(id)
        .putExtra(ZeitspielActivity.PARTIE,id)
    val oeffnen = PendingIntent.getActivity(this,0,ziel,PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    manager.notify(id,1,NotificationCompat.Builder(this,kanal)
        .setSmallIcon(R.drawable.zeitspiel_zug).setContentTitle("Du bist am Zug")
        .setContentText(eintrag.titel).setAutoCancel(true).setContentIntent(oeffnen)
        .setVisibility(NotificationCompat.VISIBILITY_PRIVATE).build())
}

// Der Android-Scheduler erneuert Gerätekennungen und holt unterbrochene Übergaben nach.
class ZeitAuftrag : JobService() {
    private val jobs = mutableMapOf<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        jobs[params.jobId] = CoroutineScope(Dispatchers.Main).launch {
            val erneut = withContext(Dispatchers.IO) {
                val id = params.extras.getString("partie")
                try {
                    val archiv = zeitArchiv()
                    if (id == null) {
                        val token = zeitToken()
                        token == null || !archiv.tokenAktualisieren(token)
                    } else {
                        archiv.partie(id).nachsenden()
                        false
                    }
                } catch (e: CancellationException) { throw e }
                catch (_: ZeitAblehnung) { false }
                catch (_: java.io.IOException) { true }
                catch (_: Exception) { false }
            }
            jobs.remove(params.jobId)
            jobFinished(params,erneut)
        }
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        jobs.remove(params.jobId)?.cancel()
        return true
    }

    companion object {
        fun planen(context: Context, id: String? = null) {
            if (BuildConfig.ZEITSPIEL_WORKER.isBlank()) return
            val extras = PersistableBundle().apply { putString("partie",id) }
            val job = JobInfo.Builder(id?.hashCode() ?: 10981,ComponentName(context,ZeitAuftrag::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setMinimumLatency(if (id == null) 0L else 30_000L)
                .setExtras(extras).build()
            // Auch bei ausgeschöpftem Job-Kontingent bleibt die Übergabe auf dem Gerät.
            runCatching { context.getSystemService(JobScheduler::class.java).schedule(job) }
        }
    }
}
