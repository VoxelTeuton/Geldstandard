package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.runtime.*
import de.teutonstudio.zentralbank.daten.karten.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.util.UUID
import java.util.zip.CRC32
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.encodeToStream

@Serializable
internal enum class EditorModus { EINZELN, MALEN, RAHMEN }

@Serializable
internal data class EditorStand(
    val name: String,
    val werkzeug: KartenWerkzeug = KartenWerkzeug.EBENE,
    val modus: EditorModus = EditorModus.EINZELN,
    val rahmen: Rahmen = Rahmen(),
    val saat: Saat = Saat(),
    val flach: DraufsichtTransformation = DraufsichtTransformation(),
    val blick: BetrachtungsTransformation = BetrachtungsTransformation(),
    val bild: String? = null,
    val referenz: KartenReferenzMetadaten? = null,
    val ausrichten: Boolean = false,
    val pol: Boolean = false,
    val leiste: Boolean = true,
)

internal data class EditorEntwurf(
    val karte: KartenVorlage, val stand: EditorStand, val datei: EntwurfsDatei,
) {
    fun referenz(): KartenReferenz? = stand.referenz?.let {
        KartenReferenz(datei.bild(requireNotNull(stand.bild)), it)
    }
}

@Serializable
private data class Eintrag(
    val karte: KartenVorlage? = null,
    val stand: EditorStand? = null,
    val strich: Long = 0,
    val werkzeug: KartenWerkzeug? = null,
    val punkt: Malpunkt? = null,
)

/** Eine Datei pro Sitzung. Ein abgerissener letzter Eintrag lässt den gültigen Präfix lesbar. */
internal class EntwurfsDatei(val ordner: File) {
    private val datei = File(ordner, "stand")
    val zeit get() = datei.lastModified()
    private val json = Json { ignoreUnknownKeys = true }
    private var bildQuelle: File? = null
    private var bildName: String? = null
    private var gueltig = 0L
    private var nummer = 0L
    private var seitBasis = 0

    fun bild(name: String): File {
        require(name.matches(Regex("[a-f0-9-]+[.]bild")))
        return File(ordner, name)
    }

    private fun sichereBild(quelle: File?): String? {
        if (quelle == null) return null
        if (quelle.parentFile == ordner) return bild(quelle.name).also { check(it.isFile) }.name
        if (quelle == bildQuelle) return bildName
        val ziel = bild("${UUID.randomUUID()}.bild")
        try {
            quelle.inputStream().use { input ->
                ziel.outputStream().use { out ->
                    input.copyTo(out)
                    out.fd.sync()
                }
            }
        } catch (e: Exception) {
            ziel.delete()
            throw e
        }
        bildQuelle = quelle
        bildName = ziel.name
        return ziel.name
    }

    // Große Kugeln ohne zusätzliche JSON-Zeichenkette und vollständige Kartenkopie schreiben.
    @OptIn(kotlinx.serialization.ExperimentalSerializationApi::class)
    private fun RandomAccessFile.schreibeKarte(karte: KartenVorlage) {
        val datei = this
        val crc = CRC32()
        val strom = object : OutputStream() {
            override fun write(b: Int) {
                datei.write(b)
                crc.update(b)
            }
            override fun write(b: ByteArray, off: Int, len: Int) {
                datei.write(b, off, len)
                crc.update(b, off, len)
            }
        }
        seek(8)
        strom.buffered().use { json.encodeToStream(Eintrag(karte = karte), it) }
        val ende = filePointer
        require(ende - 8 in 1..Int.MAX_VALUE.toLong())
        seek(0)
        writeInt((ende - 8).toInt())
        writeInt(crc.value.toInt())
        seek(ende)
    }

    private fun RandomAccessFile.pruefeKarte() {
        var rest = readInt()
        val erwartet = readInt()
        check(rest > 0 && rest <= length() - filePointer)
        val puffer = ByteArray(32 * 1024)
        val crc = CRC32()
        while (rest > 0) {
            val n = minOf(rest, puffer.size)
            readFully(puffer, 0, n)
            crc.update(puffer, 0, n)
            rest -= n
        }
        check(crc.value.toInt() == erwartet) { "Die gesicherte Karte ist unvollständig." }
    }

    private fun RandomAccessFile.schreibe(e: Eintrag) {
        val bytes = json.encodeToString(e).encodeToByteArray()
        writeInt(bytes.size)
        writeInt(CRC32().apply { update(bytes) }.value.toInt())
        write(bytes)
    }

    private fun RandomAccessFile.lies(): Eintrag? {
        if (length() - filePointer < 8) return null
        val n = readInt()
        val crc = readInt()
        if (n <= 0 || n > length() - filePointer) return null
        val bytes = ByteArray(n)
        readFully(bytes)
        if (CRC32().apply { update(bytes) }.value.toInt() != crc) return null
        return json.decodeFromString(bytes.decodeToString())
    }

    // Beim Auflisten die große Kartengrundlage überspringen, ohne sie zu deserialisieren.
    fun titel(): String = RandomAccessFile(datei, "r").use { input ->
        val groesse = input.readInt()
        require(groesse > 0 && groesse <= input.length() - 8)
        input.seek(8L + groesse)
        var name: String? = null
        while (true) {
            val eintrag = input.lies() ?: break
            if (eintrag.stand != null) name = eintrag.stand.name
        }
        requireNotNull(name)
    }

    fun laden(): EditorEntwurf {
        var stand: EditorStand? = null
        var karte: KartenVorlage? = null
        var werkzeug: KartenWerkzeug? = null
        val punkte = mutableListOf<Malpunkt>()
        fun abschliessen() {
            if (punkte.isEmpty()) return
            karte = requireNotNull(karte).bemale(punkte, requireNotNull(werkzeug))
            punkte.clear()
        }
        gueltig = 0
        nummer = 0
        seitBasis = 0
        RandomAccessFile(datei, "r").use { input ->
            while (true) {
                val e = input.lies() ?: break
                if (e.karte != null) karte = e.karte
                if (e.stand != null) stand = e.stand
                if (e.punkt != null) {
                    if (e.strich != nummer || werkzeug != e.werkzeug) abschliessen()
                    nummer = e.strich
                    werkzeug = e.werkzeug
                    punkte.add(e.punkt)
                }
                seitBasis++
                gueltig = input.filePointer
            }
        }
        abschliessen()
        return EditorEntwurf(requireNotNull(karte), requireNotNull(stand), this)
    }

    fun sichern(karte: KartenVorlage, stand: EditorStand, bild: File?, komplett: Boolean) {
        check(ordner.isDirectory || ordner.mkdirs())
        val aktuell = stand.copy(bild = sichereBild(bild))
        if (komplett || gueltig == 0L) {
            val tmp = File(ordner, "stand.tmp")
            RandomAccessFile(tmp, "rw").use {
                it.setLength(0)
                it.schreibeKarte(karte)
                it.schreibe(Eintrag(stand = aktuell))
                it.fd.sync()
                it.seek(0)
                it.pruefeKarte()
                check(it.lies()?.stand == aktuell)
            }
            Files.move(tmp.toPath(), datei.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            gueltig = datei.length()
            seitBasis = 0
        } else anhaengen(listOf(Eintrag(stand = aktuell)))
    }

    // Nur an einer Strichgrenze enthält die Vorlage schon sämtliche protokollierten Felder.
    fun strichBeendet(karte: KartenVorlage, stand: EditorStand, bild: File?) {
        if (seitBasis >= 512) sichern(karte, stand, bild, true)
    }

    private fun anhaengen(eintraege: List<Eintrag>) {
        check(gueltig > 0)
        RandomAccessFile(datei, "rw").use {
            it.setLength(gueltig)
            it.seek(gueltig)
            for (eintrag in eintraege) it.schreibe(eintrag)
            it.fd.sync()
            gueltig = it.filePointer
            seitBasis += eintraege.size
        }
    }

    fun malen(punkte: List<Malpunkt>, werkzeug: KartenWerkzeug, beginn: Boolean) {
        if (beginn) nummer++
        anhaengen(punkte.map { Eintrag(strich = nummer, werkzeug = werkzeug, punkt = it) })
    }

    fun loeschen() {
        check(ordner.name == UUID.fromString(ordner.name).toString())
        check(!ordner.exists() || ordner.deleteRecursively()) { "Entwurf konnte nicht gelöscht werden." }
    }
}

internal fun KartenAblage.entwuerfe() = editorVerzeichnis.listFiles().orEmpty()
    .filter { it.isDirectory && File(it, "stand").isFile }
    .map(::EntwurfsDatei).sortedByDescending { it.zeit }

/** Ein einziger Schreiber erhält die Reihenfolge auch beim schnellen Wechsel von Gesten. */
internal class EntwurfsSchreiber(val datei: EntwurfsDatei) {
    private val auftraege = Channel<() -> Unit>(Channel.UNLIMITED)
    private var gesendet by mutableLongStateOf(0L)
    private var fertig by mutableLongStateOf(0L)
    var fehler by mutableStateOf<String?>(null)
        private set
    val status get() = when {
        fehler != null -> "Sicherung fehlgeschlagen"
        gesendet != fertig -> "Sichert …"
        fertig > 0 -> "Gesichert"
        else -> ""
    }
    init {
        CoroutineScope(Dispatchers.IO).launch {
            for (auftrag in auftraege) auftrag()
        }
    }

    private fun sende(ersetzt: Boolean = false, aktion: () -> Unit) {
        val nr = ++gesendet
        check(auftraege.trySend {
            if (fehler == null || ersetzt) {
                try {
                    aktion()
                    fehler = null
                    fertig = nr
                } catch (e: Exception) {
                    fehler = e.message ?: "Schreibfehler"
                }
            }
        }.isSuccess)
    }

    fun sichern(karte: KartenVorlage, stand: EditorStand, bild: File?, komplett: Boolean) =
        sende(komplett) { datei.sichern(karte, stand, bild, komplett) }

    fun malen(punkte: List<Malpunkt>, werkzeug: KartenWerkzeug, beginn: Boolean) =
        sende { datei.malen(punkte, werkzeug, beginn) }

    fun strichBeendet(karte: KartenVorlage, stand: EditorStand, bild: File?) =
        sende(true) {
            if (fehler != null) datei.sichern(karte, stand, bild, true)
            else datei.strichBeendet(karte, stand, bild)
        }

    suspend fun warten() {
        val fertig = CompletableDeferred<Unit>()
        auftraege.send { fertig.complete(Unit) }
        fertig.await()
        fehler?.let { error(it) }
    }

    fun schliessen() { auftraege.close() }
}
