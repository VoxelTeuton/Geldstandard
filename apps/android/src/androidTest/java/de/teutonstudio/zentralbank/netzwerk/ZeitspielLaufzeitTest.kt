package de.teutonstudio.zentralbank.netzwerk

import android.os.SystemClock.elapsedRealtime
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import de.teutonstudio.zentralbank.BuildConfig
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.daten.zuordnung.zuSpielZustand
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.protokoll.*
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielanlageEntwurf
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/** Nur auf ausdrücklichen Aufruf. Pro Messung wird eine eigene Testpartie beim Worker angelegt. */
class ZeitspielLaufzeitTest {
    @Test fun uebergabeMitBot() = runBlocking {
        val args = InstrumentationRegistry.getArguments()
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        assumeTrue(context.packageName.endsWith(".mk3test") && args.containsKey("zeitmessung"))
        val anzahl = args.getString("zeitmessung")!!.toInt()
        require(anzahl in 1..5)
        val entwurf = SpielanlageEntwurf(zeitversetzt = true)
        entwurf.plaetze[2].botProfil = BotProfil.VORSICHTIG
        val karte = KartenRessourcen.vorlage(requireNotNull(entwurf.vorschlagDatei))
        val seed = 42L
        val aufbau = SpielSitzung(entwurf.spielDaten(karte).zuSpielZustand().kapitelStart(seed = seed))
        repeat(3) {
            val z = aufbau.zustand
            val platz = requireNotNull(z.startvorschlag())
            val plan = listOf(Auftrag(Vorgang.BAU, bau = BauteilTyp.BAHNHOF, ecke = platz.ecke)) +
                platz.felder.map { (typ, feld) -> Auftrag(Vorgang.BAU, bau = typ, feld = feld) } + Auftrag(Vorgang.ENDE)
            aufbau.aktionenAtomarAnwenden(plan.map(z::auftrag)).getOrThrow()
        }
        aufbau.planungsAktionAnwenden(aufbau.zustand.auftrag(Auftrag(Vorgang.ENDE))).getOrThrow()
        val vorlage = aufbau.alsGespeichertesSpiel(0, seed)
        val ende = aufbau.zustand.auftrag(Auftrag(Vorgang.ENDE)).zuDto()
        val http = ZeitHttp(BuildConfig.ZEITSPIEL_WORKER)
        repeat(anzahl) { nr ->
            var netz = 0L
            val transport = ZeitTransport { id, op, geraet, daten ->
                val t = elapsedRealtime()
                http.senden(id, op, geraet, daten).also {
                    val dauer = elapsedRealtime() - t
                    netz += dauer
                    Log.i("Zeitmessung", "HTTP $op $dauer ms")
                }
            }
            val ordner = context.cacheDir.resolve("zeitmessung-" + UUID.randomUUID())
            val a = ZeitArchiv(ordner.resolve("a"), transport)
            val b = ZeitArchiv(ordner.resolve("b"), transport)
            val id = a.anlegen(vorlage)
            try {
                b.anmelden(a.partie(id).abrufen().einladung(1))
                val gast = b.partie(id).abrufen()
                assertEquals(1, gast.amZug)
                val lokal = gast.spielen()
                val client = WlanSpielClient(WlanEndpunkt("zeit:$id", 0, 0), lokal)
                val anmeldung = client.beitreten(gast.name)
                val anfrage = AktionAusfuehrenAnfrageDto(aktion = ende, commandId = UUID.randomUUID().toString(),
                    expectedRevision = anmeldung.revision)
                netz = 0
                val start = elapsedRealtime()
                client.aktionAusfuehren(anmeldung.sessionToken, anfrage)
                assertTrue(lokal.uebergabe.value)
                val gespeichert = elapsedRealtime()
                val danach = b.partie(id).abrufen()
                val fertig = elapsedRealtime()
                Log.i("Zeitmessung", "Lauf ${nr + 1} lokal=${gespeichert-start} abgleich=${fertig-gespeichert} http=$netz gesamt=${fertig-start} ms")
                assertEquals(0, danach.amZug)
                assertEquals(2, danach.runde)
                val empfang = a.partie(id).abrufen()
                assertEquals(danach.runde, empfang.runde)
                assertEquals(0, empfang.amZug)
                assertEquals(1L, a.liste().single().revision)
                assertEquals(1L, b.liste().single().revision)
            } finally {
                a.partie(id).loeschen()
                ordner.deleteRecursively()
            }
        }
    }
}
