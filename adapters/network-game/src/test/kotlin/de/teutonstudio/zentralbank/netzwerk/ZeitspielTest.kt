package de.teutonstudio.zentralbank.netzwerk

import de.teutonstudio.zentralbank.anwendung.GespeichertesSpiel
import de.teutonstudio.zentralbank.anwendung.SpielerArbeitsbereichDatensatz
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.protokoll.*
import java.io.File
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZeitspielTest {
    @get:Rule val temp = TemporaryFolder()

    private fun start(): GespeichertesSpiel {
        val basis = erstelleSchnellspiel(42)
        val personen = basis.spieler.take(2).map { it.copy(steuerung=SpielerSteuerung.MENSCH) }
        val kapitel = Kapitelstand(nummer=3,reiche=personen.associate { it.id to Reich() },
            bauten=personen.mapIndexed { i,p -> Bau(i+1,p.id,BauteilTyp.BAHNHOF,ecke=KartenEcke(i*6,0),
                lager=mapOf(Rohstoff.NAHRUNG to 5,Rohstoff.BRETTER to 4,Rohstoff.ZIEGEL to 3)) })
        return GespeichertesSpiel(7,basis.copy(spielabschnitt=Spielabschnitt.REGULAER,
            rundeNullRestbestand=null,spieler=personen,kapitel=kapitel))
    }

    @Test fun uebersichtZeigtEigeneUndBeigetretenePartienAuchOfflineNachNeustart() {
        val offline = ZeitTransport { _, _, _, _ -> error("Die Übersicht braucht kein Netz") }
        val archiv = ZeitArchiv(temp.root, offline)
        val eigene = archiv.anlegen(start())
        val andere = ZeitZugang(UUID.randomUUID().toString(), 0, zeitGeheimnis(), zeitGeheimnis(),
            codes = listOf(zeitGeheimnis()))
        val gast = archiv.anmelden(andere.einladung(1))
        assertEquals(gast, archiv.anmelden(andere.einladung(1)))
        val neu = ZeitArchiv(temp.root, offline)
        assertEquals(listOf(eigene, gast).sorted(), neu.liste().map { it.id }.sorted())
        assertNull(neu.partie(gast).vorschauAktualisieren().vorschau)
        assertFalse(neu.partie(eigene).vorschauAktualisieren().meinZug)
        neu.partie(gast).vergessen()
        assertEquals(eigene, neu.liste().single().id)
    }

    @Test fun vorschauErgaenztAlteZugaengeUndBelaesstBeiFehlernDenLetztenStand() {
        val id = UUID.randomUUID().toString()
        val z = ZeitZugang(id, 1, zeitGeheimnis(), zeitGeheimnis(), revision = 2)
        val datei = File(temp.root, "$id.json")
        val alt = zeitJson.encodeToJsonElement(z).jsonObject
        datei.writeText(JsonObject(alt - "vorschau").toString())
        var revision = 3L
        val spiel = start()
        val paket = ZeitPaket(id, z.schluessel).schreiben(spiel, revision, 0)
        val archiv = ZeitArchiv(temp.root, ZeitTransport { _, op, _, daten ->
            assertEquals("state", op)
            assertTrue(daten.isEmpty())
            buildJsonObject {
                put("rev", revision); put("turn", 0); put("count", 2); put("blob", paket)
            }
        })
        assertNull(archiv.liste().single().vorschau)
        val eintrag = archiv.partie(id).vorschauAktualisieren()
        assertEquals(2L, eintrag.revision)
        assertEquals(3L, eintrag.vorschau?.revision)
        assertEquals(spiel.zuUebersicht().runde, eintrag.vorschau?.runde)
        assertFalse(eintrag.meinZug)
        revision = 2
        assertThrows(IllegalStateException::class.java) { archiv.partie(id).vorschauAktualisieren() }
        revision = 4
        assertTrue(runCatching { archiv.partie(id).vorschauAktualisieren() }.isFailure)
        assertEquals(eintrag, archiv.liste().single())
        val beendet = eintrag.copy(vorschau = eintrag.vorschau!!.copy(amZug = -1))
        assertFalse(beendet.meinZug)
    }

    @Test fun andererZugriffKannEineGepufferteUebergabeBeiGleicherRevisionErsetzen() {
        val id = UUID.randomUUID().toString()
        val zugang = ZeitZugang(id, 1, zeitGeheimnis(), zeitGeheimnis(), revision = 2)
        File(temp.root, "$id.json").writeText(zeitJson.encodeToString(zugang))
        val spiel = start()
        val vorschau = ZeitVorschau(2, spiel.zuUebersicht().runde, 0, spiel.startzustand.spieler.map { it.name })
        val gesendet = mutableListOf<String>()
        val netz = ZeitTransport { _, op, _, daten ->
            assertEquals("turn", op)
            gesendet += daten.getValue("blob").jsonPrimitive.content
            buildJsonObject {}
        }
        val archiv = ZeitArchiv(temp.root, netz)
        val partie = archiv.partie(id)
        partie.sichern(2, spiel, vorschau)
        val hintergrund = ZeitArchiv(temp.root, netz).partie(id)
        hintergrund.sichern(2, spiel)
        archiv.partie(id).nachsenden()
        assertTrue(gesendet.isEmpty())

        hintergrund.sichern(2, spiel.copy(seed = 17), vorschau)
        partie.nachsenden()
        val aktuell = ZeitPaket(id, zugang.schluessel).lesen(gesendet.single(), 3, 0)
        assertEquals(17L, aktuell.seed)
    }

    @Test fun signierterZugErlaubtWederFremdeBefehleNochAndereBasisOderNachtraeglicheAenderung() {
        val spiel = start().copy(id = 0)
        val schluessel = ZeitSignatur.neu()
        val zugang = ZeitZugang(UUID.randomUUID().toString(), 0, zeitGeheimnis(), zeitGeheimnis(),
            signatur = schluessel, gruender = schluessel.publicKey.zeitHash())
        val nachweis = zugang.nachweis(spiel, 0)
        nachweis.pruefen(zugang.id, schluessel.publicKey)
        assertThrows(IllegalStateException::class.java) {
            nachweis.copy(turn = 1).pruefen(zugang.id, schluessel.publicKey)
        }
        val stand = LokalerStand(0, nachweis.hash, spiel, mapOf(0 to schluessel.publicKey))
        val zug = Zugnachweis(1, 0, 1, stand.hash, "unbekannt", "paket")
        val auftrag = Auftrag(Vorgang.ENDE)
        val fremd = de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion.Kapitel(
            spiel.menschen[1].id, 1, auftrag)
        val befehl = ZeitBefehl("test", 0, fremd)
        assertThrows(IllegalArgumentException::class.java) { stand.anwenden(zug, listOf(befehl), zugang.id, stand.keys) }
        assertThrows(IllegalArgumentException::class.java) {
            stand.anwenden(zug.copy(prev = "andere Basis"), listOf(befehl.copy(
                aktion = fremd.copy(spieler = spiel.menschen[0].id))), zugang.id, stand.keys)
        }
        assertEquals(stand.hash, spiel.zustandsHash())
    }

    @Test fun gs2HashBleibtMitDemBisherigenGeordnetenJsonKompatibel() {
        fun sortiert(wert: JsonElement): JsonElement = when (wert) {
            is JsonObject -> JsonObject(wert.toSortedMap().mapValues { sortiert(it.value) })
            is JsonArray -> JsonArray(wert.map(::sortiert))
            else -> wert
        }
        val json = Json(zeitJson) { allowStructuredMapKeys = true; encodeDefaults = false }
        val bot = buildJsonObject {
            put("z", JsonNull)
            putJsonArray("a\n\"ä") {
                add(8)
                add("B\\A")
                add(buildJsonObject { put("y", false); put("x", -2.0) })
            }
        }
        val spiel = start()
        val mitBot = spiel.mitMetadaten(mapOf(ZeitPaket.BOT to SpielerArbeitsbereichDatensatz(inhalt = bot)))
        for (s in listOf(spiel, mitBot)) {
            val stand = sortiert(json.encodeToJsonElement(SpielZustand.serializer(), s.aktuellerZustand()))
            val daten = s.arbeitsbereiche[ZeitPaket.BOT]?.inhalt?.let(::sortiert)
            val erwartet = "GS2/${s.engineVersion}/${s.seed}/${s.revision}/$stand/$daten".zeitHash()
            assertEquals(erwartet, s.zustandsHash())
        }
    }

    @Test fun spieldateiVertrautNurDenSelbstGeschriebenenBytes() {
        val datei = temp.newFile()
        val lokal = LokaleSpieldatei(datei, Entwurf.serializer())
        val a = Entwurf(2, start(), "Paket A", "nur im Speicher")
        lokal.speichern(a)
        assertSame(a, lokal.lesen())
        val original = datei.readText()
        assertFalse(original.contains("eigenerHash"))
        assertNull(LokaleSpieldatei(datei, Entwurf.serializer()).lesen()!!.eigenerHash)
        val zeit = datei.lastModified()
        datei.writeText(original.replace("Paket A", "Paket B"))
        datei.setLastModified(zeit)
        val b = requireNotNull(lokal.lesen())
        assertEquals("Paket B", b.uebergabe)
        assertNull(b.eigenerHash)
        assertSame(b, lokal.lesen())
        datei.writeText("{")
        assertTrue(runCatching { lokal.lesen() }.isFailure)
        lokal.vergessen()
        assertNull(lokal.lesen())
    }

    @Test fun beideDateienEnthaltenWeiterhinDenVollstaendigenSpielstand() {
        val spiel = start().mitMetadaten(mapOf("privat" to SpielerArbeitsbereichDatensatz(
            inhalt = buildJsonObject { put("Text", "Ä, \"spiel\": { }\n運") },
        )))
        val entwurf = Entwurf(3, spiel, "Paket", spiel.zustandsHash())
        val stand = LokalerStand(4, spiel.zustandsHash(), spiel, mapOf(0 to "A", 1 to "B"))
        val zugdatei = temp.newFile()
        val standdatei = temp.newFile()
        LokaleSpieldatei(zugdatei, Entwurf.serializer()).speichern(entwurf, entwurf.kopie)
        LokaleSpieldatei(standdatei, LokalerStand.serializer()).speichern(stand, entwurf.kopie)
        entwurf.bestaetigt()
        assertNull(entwurf.kopie)
        assertEquals(zeitJson.encodeToString(entwurf), zugdatei.readText())
        assertEquals(zeitJson.encodeToString(stand), standdatei.readText())
        assertEquals(spiel, zeitJson.decodeFromString<Entwurf>(zugdatei.readText()).spiel)
        assertEquals(stand, zeitJson.decodeFromString<LokalerStand>(standdatei.readText()))
    }

    @Test fun geschuetztesPaketIstAnPartieZugUndPlatzGebunden() {
        val id = UUID.randomUUID().toString()
        val key = zeitGeheimnis()
        val paket = ZeitPaket(id,key)
        val vorher = start().copy(arbeitsbereiche=mapOf("privat" to SpielerArbeitsbereichDatensatz()))
        val blob = paket.schreiben(vorher,1,1)
        assertTrue(paket.lesen(blob,1,1).arbeitsbereiche.isEmpty())
        assertNotEquals(blob,paket.schreiben(vorher,1,1))
        assertTrue(runCatching { paket.lesen(blob,2,1) }.isFailure)
        assertTrue(runCatching { paket.lesen(blob,1,0) }.isFailure)
        assertTrue(runCatching { ZeitPaket("andere",key).lesen(blob,1,1) }.isFailure)
        assertTrue(runCatching { ZeitPaket(id,zeitGeheimnis()).lesen(blob,1,1) }.isFailure)
        assertTrue(runCatching { ZeitHttp("http://worker.test") }.isFailure)
    }

    private fun ZeitSitzung.anmelden(name: String): SpielSitzungDto {
        val antwort = bearbeiten(NetzwerkAnfrage("POST","/api/v1/games/0/join",
            inhalt=zeitJson.encodeToString(SpielBeitretenAnfrageDto(anmeldungen=listOf(SpielerAnmeldungDto(name,""))))))
        assertTrue(antwort.inhalt,antwort.status in 200..299)
        return zeitJson.decodeFromString(antwort.inhalt)
    }

    private fun aktion(sitzung: SpielSitzungDto, auftrag: Auftrag, zug: Long = 1): NetzwerkAnfrage {
        val aktion = de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion.Kapitel(
            SpielerId(sitzung.spielerId),zug,auftrag)
        val dto = AktionAusfuehrenAnfrageDto(aktion=aktion.zuDto(),
            commandId=UUID.randomUUID().toString(), expectedRevision=sitzung.revision)
        return NetzwerkAnfrage("POST","/api/v1/games/0/actions",
            mapOf("Authorization" to "Bearer ${sitzung.sessionToken}"),zeitJson.encodeToString(dto))
    }

    @Test fun schreibfehlerNimmtLokalenSchrittZurueck() {
        val start = start()
        val router = ZeitSitzung(start.copy(id=0),0,0) { _,_ -> throw IOException() }
        val sitzung = router.anmelden(start.startzustand.spieler.first().name)
        val zug = aktion(sitzung,Auftrag(Vorgang.ENDE))
        repeat(2) { assertTrue(runCatching { router.bearbeiten(zug) }.exceptionOrNull() is IOException) }
        assertFalse(router.uebergabe.value)
    }

    @Test fun zweiGeraeteMitEchtemWorkerNeustartUndVerlorenerBestaetigung() = workerTest(false)
    @Test fun lokaleStaendeMitEchtemWorkerNeustartUndVerlorenerBestaetigung() = workerTest(true)

    @Test fun direkthandelVorUebergabeMitNeustartUndErneuterPruefung() = workerTest(true, direkt = true)

    private fun workerTest(lokal: Boolean, direkt: Boolean = false) {
        val script = File("../../apps/zeitspiel/test-bridge.mjs")
        assertTrue(script.absolutePath,script.isFile)
        val node = runCatching { ProcessBuilder("node","-e","require('node:sqlite')").start().waitFor() }.getOrNull()
        assumeTrue("Integrationstest benötigt Node mit node:sqlite",node == 0)
        val prozess = ProcessBuilder("node",script.absolutePath).redirectError(ProcessBuilder.Redirect.INHERIT).start()
        val eingang = prozess.inputStream.bufferedReader()
        val ausgang = prozess.outputStream.bufferedWriter()
        var uebergaben = 0
        val transport = ZeitTransport { id,op,device,data ->
            val anfrage = buildJsonObject {
                put("id",id); put("op",op); put("device",device); put("data",data)
            }
            ausgang.write(anfrage.toString()+"\n")
            ausgang.flush()
            val antwort = requireNotNull(eingang.readLine())
            check(antwort.startsWith("200 ")) { "$op: $antwort" }
            if (op == (if (lokal) "zug" else "turn") && ++uebergaben == 1) throw IOException("Antwort verloren")
            zeitJson.parseToJsonElement(antwort.substringAfter(' ')).jsonObject
        }
        try {
            val ordner = temp.newFolder()
            val a = ZeitArchiv(ordner,transport, lokalePartien = lokal)
            val gastOrdner = temp.newFolder()
            val b = ZeitArchiv(gastOrdner,transport)
            val id = a.anlegen(start())
            val blick = a.partie(id).abrufen("eins")
            val code = blick.einladung(1)
            assertTrue(runCatching { b.anmelden(code.dropLast(1)) }.isFailure)
            assertEquals(id,b.anmelden(code))
            val gast = b.partie(id).abrufen("zwei")
            assertEquals(0,gast.amZug)
            assertEquals(1,gast.platz)
            assertTrue(a.liste().single().meinZug)
            assertFalse(b.liste().single().meinZug)
            assertEquals(blick.runde, a.liste().single().vorschau?.runde)
            val sitzung = blick.spielen()
            assertTrue(runCatching { sitzung.anmelden(gast.name) }.isFailure)
            val token = sitzung.anmelden(blick.name)
            var revision = token.revision
            if (direkt) {
                val aktiv = requireNotNull(sitzung.handel)
                val wartesitzung = gast.spielen()
                val gastToken = wartesitzung.anmelden(gast.name)
                val wartet = requireNotNull(wartesitzung.handel)
                val angebot = Auftrag(Vorgang.ANGEBOT, partner=SpielerId(gastToken.spielerId),
                    geben=Rohstoff.BRETTER, nehmen=Rohstoff.ZIEGEL, unterschrift="AA")
                fun buchen(a: Auftrag) {
                    val r = sitzung.bearbeiten(aktion(token.copy(revision = revision), a))
                    assertEquals(r.inhalt, 200, r.status)
                    revision++
                }
                var letzte = ""
                var gebucht = 0
                // Der Anbieter erhält den öffentlichen Schlüssel erst beim ersten Kontakt.
                buchen(angebot)
                fun verbinden() = wartet.verbinden { text ->
                    assertTrue(text.startsWith("H1:0:"))
                    letzte = text.replaceFirst("H1:0:", "H1:1:")
                    if (aktiv.empfangen(letzte)) gebucht++
                    true
                }
                verbinden()
                assertTrue(wartet.sicht.value.angebote.isEmpty())
                aktiv.verbinden { text ->
                    assertTrue(text.startsWith("H1:1:"))
                    wartet.empfangen(text.replaceFirst("H1:1:", "H1:0:"))
                    true
                }
                val g = wartet.sicht.value.angebote.single()
                assertEquals(angebot, g.angebot)
                // Diese lokale Änderung darf die Unterschrift weder entwerten noch verloren gehen.
                buchen(Auftrag(Vorgang.FREIGEBEN, 1, geben=Rohstoff.NAHRUNG, menge=1))
                assertEquals(409, wartesitzung.bearbeiten(aktion(gastToken, Auftrag(Vorgang.ENDE))).status)
                assertFalse(runBlocking { wartet.antworten(Auftrag(Vorgang.ENDE)) })
                assertTrue(runBlocking { wartet.antworten(Auftrag(Vorgang.ANNEHMEN, g.id, unterschrift="BB")) })
                revision++
                assertTrue(wartet.sicht.value.antworten.single().angenommen)
                assertTrue(wartet.sicht.value.angebote.isEmpty())
                assertFalse(aktiv.empfangen(letzte))
                // Auch mit dem gemeinsamen Spielschlüssel kann der Zugspieler
                // die unterzeichnete Antwort nicht auf ein anderes Angebot übertragen.
                val zugang = zeitJson.decodeFromString<ZeitZugang>(File(ordner, "$id.json").readText())
                val paket = ZeitPaket(id, zugang.schluessel)
                val antwort = zeitJson.parseToJsonElement(paket.handelLesen(letzte.substringAfterLast(':'), 0, 1, 0)).jsonObject
                assertEquals(1, gebucht)
                buchen(angebot)
                wartet.trennen()
                assertTrue(wartet.sicht.value.angebote.isEmpty())
                verbinden()
                val zweites = wartet.sicht.value.angebote.single()
                val geaendert = zeitJson.decodeFromJsonElement(
                    de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion.Kapitel.serializer(), antwort.getValue("aktion"))
                    .copy(auftrag = Auftrag(Vorgang.ANNEHMEN, zweites.id, unterschrift="BB"))
                val fremd = JsonObject(antwort + ("aktion" to zeitJson.encodeToJsonElement(geaendert)))
                assertFalse(aktiv.empfangen("H1:1:" + paket.handel(fremd.toString(), 0, 1, 0)))
                assertEquals(zweites, wartet.sicht.value.angebote.single())
                assertTrue(runBlocking { wartet.antworten(Auftrag(Vorgang.HANDEL_ABLEHNEN, zweites.id)) })
                revision++
                assertFalse(wartet.sicht.value.antworten.last().angenommen)
                buchen(angebot)
                val drittes = wartet.sicht.value.angebote.single()
                assertTrue(runBlocking { wartet.antworten(drittes.gegenangebot().copy(unterschrift="BB")) })
                revision++
                assertEquals(3, gebucht)
                assertTrue(wartet.sicht.value.angebote.isEmpty())
                assertFalse(sitzung.uebergabe.value)
                assertEquals(0, uebergaben)
            }
            val schritt = sitzung.bearbeiten(aktion(token.copy(revision = revision),Auftrag(Vorgang.FREIGEBEN,1,geben=Rohstoff.BRETTER,menge=2)))
            assertEquals(schritt.inhalt,200,schritt.status)
            // App während eines noch nicht abgeschlossenen Zugs schließen und erneut öffnen.
            var geplant = 0
            val weiter = ZeitArchiv(ordner,transport).partie(id).abrufen().spielen { geplant++ }
            val neu = weiter.anmelden(blick.name)
            assertEquals(revision + 1,neu.revision)
            val ende = aktion(neu,Auftrag(Vorgang.ENDE))
            val ergebnis = weiter.bearbeiten(ende)
            assertEquals(ergebnis.inhalt,200,ergebnis.status)
            assertTrue(weiter.uebergabe.value)
            assertEquals(1,geplant)
            val wartet = a.partie(id).vorschauAktualisieren()
            assertFalse(wartet.meinZug)
            assertTrue(wartet.vorschau!!.uebergabeAusstehend)
            assertEquals(0, uebergaben)
            assertEquals(409,weiter.bearbeiten(ende).status)
            if (lokal) {
                // Auch bei warmer Partie müssen beide Dateien unabhängig geprüft werden.
                for (endung in listOf("zug", "stand")) {
                    val datei = File(ordner, "$id.$endung")
                    val original = datei.readText()
                    val daten = zeitJson.parseToJsonElement(original).jsonObject
                    val spiel = daten.getValue("spiel").jsonObject
                    datei.writeText(JsonObject(daten + ("spiel" to JsonObject(spiel + ("seed" to JsonPrimitive(-42L))))).toString())
                    repeat(2) {
                        assertThrows(IllegalStateException::class.java) { a.partie(id).nachsenden() }
                        assertEquals(0, uebergaben)
                    }
                    datei.writeText(original)
                }
            }
            assertTrue(runCatching { a.partie(id).nachsenden() }.exceptionOrNull() is IOException)
            assertEquals(1,ZeitArchiv(ordner,transport).partie(id).abrufen().amZug)
            // GS2 wiederholt exakt dasselbe Paket, der Worker bestätigt die alte Annahme.
            assertEquals(if (lokal) 2 else 1,uebergaben)
            val amZug = b.partie(id).vorschauAktualisieren()
            assertTrue(amZug.meinZug)
            assertEquals(0L, amZug.revision)
            assertEquals(1L, amZug.vorschau?.revision)
            assertEquals(amZug, b.liste().single())
            val ziel = b.partie(id).abrufen()
            assertEquals(ziel.platz,ziel.amZug)
            val zweiter = ziel.spielen()
            val spielerB = zweiter.anmelden(ziel.name)
            assertTrue(spielerB.revision > 1)
            val zurueck = zweiter.bearbeiten(aktion(spielerB,Auftrag(Vorgang.ENDE),2))
            assertEquals(zurueck.inhalt,200,zurueck.status)
            assertTrue(zweiter.uebergabe.value)
            assertEquals(0,b.partie(id).abrufen().amZug)
            val vorschau = a.partie(id).vorschauAktualisieren()
            assertTrue(vorschau.meinZug)
            assertEquals(vorschau, ZeitArchiv(ordner,transport).liste().single())
            val naechsteRunde = a.partie(id).abrufen()
            assertEquals(naechsteRunde.runde, vorschau.vorschau?.runde)
            assertTrue(naechsteRunde.runde > blick.runde)
            assertEquals(naechsteRunde.platz,naechsteRunde.amZug)
            assertTrue(naechsteRunde.spielen().anmelden(blick.name).revision > spielerB.revision)
            assertEquals(if (lokal) 3 else 2,uebergaben)
            if (lokal) {
                // Gerätezugang bleibt erhalten, die bestätigte Basis ist verloren.
                assertTrue(File(gastOrdner, "$id.stand").delete())
                val ohneBasis = ZeitArchiv(gastOrdner, transport).partie(id)
                val fehler = runCatching { ohneBasis.abrufen() }.exceptionOrNull()
                assertTrue(fehler?.message.orEmpty().contains("Stand fehlt"))
                a.partie(id).abrufen()
                val gerettet = ohneBasis.abrufen()
                assertEquals(naechsteRunde.revision, gerettet.revision)
                assertEquals(naechsteRunde.runde, gerettet.runde)
                assertEquals(naechsteRunde.amZug, gerettet.amZug)
            }
            assertTrue(b.tokenAktualisieren("neu"))
            a.partie(id).loeschen()
            assertTrue(a.liste().isEmpty())
            assertTrue(runCatching { b.partie(id).abrufen() }.isFailure)
        } finally { prozess.destroy() }
    }
}
