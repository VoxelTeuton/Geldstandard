package de.teutonstudio.zentralbank.netzwerk

// Im Manifest deaktiviert. Lokale Builds benötigen weder Firebase noch Google Play.
class ZeitPushDienst : android.app.Service() {
    override fun onBind(intent: android.content.Intent?) = null
    companion object {
        const val vorhanden = false
        fun token(context: android.content.Context): String? = null
    }
}
