package de.teutonstudio.zentralbank.netzwerk

import android.content.Context
import com.google.firebase.messaging.FirebaseMessaging
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import java.io.File

class ZeitPushDienst : FirebaseMessagingService() {
    override fun onRegistered(installationId: String) {
        datei(this).atomarSchreiben(installationId)
        if (benachrichtigungenErlaubt()) ZeitAuftrag.planen(this)
    }

    override fun onMessageReceived(message: RemoteMessage) {
        val id = message.data["partie"] ?: return
        val revision = message.data["revision"]?.toLongOrNull() ?: return
        zeitHinweis(id,revision)
    }

    companion object {
        const val vorhanden = true
        private fun datei(context: Context) = File(context.noBackupFilesDir,"zeitspiel-fid")

        // Die FID erst nach bestätigter FCM-Registrierung verwenden. Die Zustellung
        // erfolgt asynchron in onRegistered, auch nach einem Wechsel der Kennung.
        fun token(context: Context): String? = runCatching {
            val fcm = FirebaseMessaging.getInstance()
            if (!fcm.isAutoInitEnabled) fcm.isAutoInitEnabled = true
            val datei = datei(context)
            if (datei.isFile) datei.readText() else {
                fcm.register()
                null
            }
        }.getOrNull()
    }
}
