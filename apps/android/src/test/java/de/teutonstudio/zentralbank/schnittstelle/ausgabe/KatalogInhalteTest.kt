package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import androidx.compose.ui.geometry.Offset
import de.teutonstudio.zentralbank.fachlogik.kapitel.holzbau
import de.teutonstudio.zentralbank.fachlogik.modell.Bohrinsel
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilArt
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.KriegsEinheitTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KatalogInhalteTest {
    @Test fun reinIndustrielleEinzelartikelStehenRechts() {
        val seiten = katalogTreffer("").associateBy { it.seite.id }
        for (id in listOf("SYNTHETIK_KOHLEWERK", "STAHLFABRIK", "HAUPTBAHNHOF", "GROSSHAFEN", "EISENBAHNLINIE", "KRIEGSSCHIFF")) {
            assertEquals(id, KatalogZeilenart.RECHTS, seiten.getValue(id).seite.ziele.zeilenart())
        }
    }

    @Test fun gebaeudepaareTeilenEineZeile() {
        fun zeile(id: String) = katalogTreffer("").single { it.seite.ziele.any { z -> z.eintrag.id==id } }.seite.ziele
        assertEquals(listOf("Viehhof","Viehzucht"),zeile("VIEHHOF").map { it.eintrag.titel })
        assertEquals(listOf("Fischer","Fischzucht"),zeile("ANGLER").map { it.eintrag.titel })
        for (id in listOf("VIEHHOF","ANGLER","BOHRTURM","RAFFINERIE")) assertEquals(KatalogZeilenart.PAAR,zeile(id).zeilenart())
    }

    @Test fun oelanlagenZeigenNurFuenfStahlAlsBaukosten() {
        val artikel = KatalogBereich.WIRTSCHAFT.artikel().associateBy { it.id }
        for (id in listOf("BOHRTURM", "BOHRINSEL", "RAFFINERIE", "SYNTHETIK_RAFFINERIE")) {
            val kosten = artikel.getValue(id).rohstoffe.single { it.art == KatalogRohstoffArt.BAU }
            assertEquals(id, mapOf(Rohstoff.STAHL to 5), kosten.mengen)
        }
    }

    @Test fun gleichnamigeBetriebeHabenEinenArtikelMitBeidenBaukostensaetzen() {
        val gemeinsam = KatalogBereich.WIRTSCHAFT.artikel().filter { it.baukostenRohstoffstandard != null }
        assertEquals(setOf("FOERSTER", "SCHREINER", "ZIEGELBRENNER", "ACKERBAU", "BRAUEREI",
            "WINDMUEHLE", "BAECKER", "METZGER"), gemeinsam.map { it.id }.toSet())
        for (betrieb in gemeinsam) {
            val seite = katalogTreffer(betrieb.titel).first().seite
            assertEquals(KatalogZeilenart.DURCHGEHEND, seite.ziele.zeilenart())
            val ziel = seite.ziele.single()
            assertEquals(betrieb, ziel.eintrag)
            assertEquals(ziel, PrimitiverWirtschaftsgraph.knoten.getValue(betrieb.id).modelle.single().ziel)
            assertEquals(ziel, WirtschaftsGraph.knoten.getValue(betrieb.id).modelle.single().ziel)
            assertEquals(holzbau, betrieb.baukostenRohstoffstandard)
            assertEquals(BauteilTyp.valueOf(betrieb.id).kosten, betrieb.rohstoffe.single { it.art == KatalogRohstoffArt.BAU }.mengen)
            assertEquals(1, betrieb.angaben.count { it.titel == "Bauplatz" })
            assertTrue(betrieb.angaben.any { it.titel == "Renovierung" })
        }
    }

    @Test fun primitiverGraphVerlinktDieHistorischenBautenMitIhrenRezepten() {
        val p = PrimitiverWirtschaftsgraph
        val historisch = KatalogBereich.entries.flatMap { it.artikel() }.filter { it.historisch || it.baukostenRohstoffstandard != null }
        assertEquals(historisch.map { it.id }.toSet() + de.teutonstudio.zentralbank.fachlogik.kapitel.grundwaren.map { it.name } + setOf("GOLD","MUENZPRAEGER"),
            p.knoten.keys)
        assertTrue(p.knoten.values.none { a -> p.knoten.values.any { b -> a!=b && a.rahmen.overlaps(b.rahmen) } })
        fun bedarf(id: String) = p.versorgung.filter { it.nach.id==id }.associate { it.von.id to it.menge }
        assertEquals(mapOf("NAHRUNG" to 1,"STAMM" to 1),bedarf("MARKTPLATZ"))
        assertEquals(mapOf("NAHRUNG" to 2,"STAMM" to 3),bedarf("GROSSMARKTPLATZ"))
        assertEquals(mapOf("STAMM" to 2),bedarf("STEG"))
        val marsch=p.pfeile.single { it.nach.id=="PYROMANE" }
        assertEquals("NAHRUNG",marsch.von.id)
        assertEquals(1,marsch.menge)
        assertEquals(muenzpraeger,p.knoten.getValue("MUENZPRAEGER").modelle.single().ziel.eintrag)
        assertEquals("GOLD",p.pfeile.single { it.nach.id=="MUENZPRAEGER" }.von.id)
        assertEquals("MUENZPRAEGER",p.pfeile.single { it.nach.id=="KIPPER_WIGGER" }.von.id)
        assertEquals("GOLDGRUBE",p.pfeile.single { it.nach.id=="GOLD" }.von.id)
        assertEquals("ZIEGELBRENNER",p.pfeile.single { it.nach.id=="ZIEGEL" }.von.id)
        assertTrue(p.knoten.keys.none { it in setOf("STAHL","MARK","ANLEIHE","DIESEL") })
        for (bau in historisch) assertEquals(bau,p.knoten.getValue(bau.id).modelle.single().ziel.eintrag)
    }

    @Test fun bauteileUndEinheitenHabenModellbilderUndInstandhaltungEinEigenesPiktogramm() {
        assertEquals(KatalogPiktogramm.INSTANDHALTUNG, instandhaltung.piktogramm)
        assertNull(instandhaltung.modell)
        assertEquals(SpielbrettModellAsset.ZENTRALBANK, zentralbank.modell)
        assertEquals(de.teutonstudio.zentralbank.R.drawable.katalog_zentralbank, zentralbank.symbol)
        val einheiten = KatalogBereich.MILITAER.eintraege().associateBy { it.id }
        assertEquals(de.teutonstudio.zentralbank.R.drawable.katalog_panzer, einheiten.getValue("PANZER").symbol)
        assertEquals(de.teutonstudio.zentralbank.R.drawable.katalog_kriegsschiff, einheiten.getValue("KRIEGSSCHIFF").symbol)
    }

    @Test fun muenzpraegerUndZentralbankStehenVorDenKapitelnUndInstandhaltungUnterInfrastruktur() {
        assertEquals(listOf("MUENZPRAEGER","ZENTRALBANK"), banken.map { it.id })
        val bank = katalogTreffer("Geschäftsbank").first()
        assertTrue(bank.einstieg.istGeschaeftsbank)
        assertEquals(KatalogBereich.WIRTSCHAFT, bank.seite.bereich)
        assertEquals(listOf("KIPPER_WIGGER", "GESCHAEFTSBANK"), bank.seite.ziele.map { it.eintrag.id })
        assertEquals(bank.seite.grund, katalogTreffer("Kipper & Wigger").first().einstieg)
        assertEquals(bank.seite.grund, katalogTreffer("Kipper&Wigger").first().einstieg)
        assertTrue(katalogTreffer("Tresorbank").isEmpty())
        assertEquals("Goldkilo", rohstoffZiele.getValue(Rohstoff.GOLD).eintrag.titel)
        assertTrue(KatalogBereich.entries.flatMap { it.artikel() }.none { it in banken })
        for (bank in banken) {
            val treffer = katalogTreffer(bank.titel).first()
            assertEquals(bank, treffer.einstieg.eintrag)
            assertEquals(banken, treffer.seite.ziele.map { it.eintrag })
        }
        assertTrue(zentralbank.passtZu("Zentralbank"))
        assertTrue(zentralbank.passtZu("Preisinflation"))
        assertEquals(listOf(KatalogBereich.INFRASTRUKTUR),
            KatalogBereich.entries.filter { instandhaltung in it.artikel() })
        assertTrue(instandhaltung.passtZu("Instandhaltung"))
    }

    @Test fun wirtschaftsgebaeudeStehenPaarweiseUndEinzelnVerlinkbarImRegelbuch() {
        val seiten = katalogTreffer("").map { it.seite }.filter { it.bereich == KatalogBereich.WIRTSCHAFT }
        val paare = seiten.filter { it.zweitesZiel != null }
        val ids = paare.map { seite -> seite.ziele.map { it.eintrag.id } }
        for (paar in listOf(
            listOf("ALT_VIEHHOF", "VIEHHOF"), listOf("ALT_ANGLER", "ANGLER"),
            listOf("LEHMGRUBE", "LEHMINE"),
            listOf("GOLDGRUBE", "GOLDMINE"), listOf("EISENGRUBE", "EISENMINE"), listOf("KOHLEGRUBE", "KOHLEMINE"),
            listOf("BOHRTURM", "BOHRINSEL"), listOf("RAFFINERIE", "SYNTHETIK_RAFFINERIE"),
        )) assertTrue(paar.toString(), paar in ids)
        assertEquals(seiten.indexOfFirst { it.id == "LEHMGRUBE" } + 1,
            seiten.indexOfFirst { it.id == "ZIEGELBRENNER" })
        for (seite in paare) for (ziel in seite.ziele) {
            assertEquals(KatalogTreffer(seite, ziel), katalogTreffer(ziel.eintrag.titel).first())
            assertEquals(1, seiten.count { ziel in it.ziele })
        }
    }

    @Test fun infrastrukturZeigtHistorischeVorlaeuferLinksUndIndustrieRechts() {
        val seiten = katalogTreffer("").map { it.seite }.filter { it.bereich == KatalogBereich.INFRASTRUKTUR }
        assertEquals(listOf(
            listOf("INSTANDHALTUNG"), listOf("MARKTPLATZ", "BAHNHOF"),
            listOf("GROSSMARKTPLATZ", "GROSSBAHNHOF"), listOf("HAUPTBAHNHOF"),
            listOf("STEG", "HAFEN"), listOf("GROSSHAFEN"), listOf("EISENBAHNLINIE"),
            listOf("SEGELBOOT", "FRACHTSCHIFF"), listOf("LAGERHUETTE", "LAGER"),
            listOf("WARENKUTSCHE", "LASTKRAFTWAGEN"),
        ), seiten.map { seite -> seite.ziele.map { it.eintrag.id } })
        for (seite in seiten.filter { it.zweitesZiel != null }) {
            for (ziel in seite.ziele) {
                val treffer = katalogTreffer(ziel.eintrag.titel)
                assertEquals(ziel, treffer.first().einstieg)
                assertEquals(seite, treffer.single { it.seite == seite }.seite)
                assertEquals(ziel, gebaeudeKatalogziel(ziel.eintrag.modell, ziel.eintrag.titel))
            }
        }
    }

    @Test
    fun uebersichtVerlinktAlleRohstoffeUndGebaeudeGenauEinmal() {
        assertEquals(wirtschaftsuebersicht, KatalogBereich.WIRTSCHAFT.artikel().first())
        assertEquals("Wirtschaftsgraph", wirtschaftsuebersicht.titel)
        assertTrue(wirtschaftsuebersicht.passtZu("Wirtschaftsgraph"))
        assertTrue(wirtschaftsuebersicht.passtZu("Wirtschaftsübersicht"))
        assertTrue(wirtschaftsuebersicht.passtZu("Währungsstandard"))
        val knoten = WirtschaftsGraph.knoten
        val gebaeude = BauteilTyp.entries.filter { it.art != BauteilArt.HANDELSLINIE }.map { it.name }
        val erwartet = gebaeude + KriegsEinheitTyp.entries.map { it.name } + listOf("PYROMANE", "BOHRINSEL", "LASTKRAFTWAGEN") + Rohstoff.entries.map { it.name } + listOf("ANLEIHE", "MARK")
        val modelle = knoten.values.flatMap { it.modelle }
        assertEquals(erwartet.sorted(), modelle.map { it.id }.sorted())
        assertEquals(49, knoten.size)
        val lager = knoten.getValue("LAGER")
        val bank = knoten.getValue("GESCHAEFTSBANK")
        assertEquals(bank.mitte.x, lager.mitte.x)
        assertTrue(lager.rahmen.bottom < bank.rahmen.top)
        assertTrue(knoten.getValue("BAHNHOF").rahmen.top > WirtschaftsGraph.nahrung.mitte.y)
        for (modell in modelle) {
            assertTrue(modell.id, modell.ziel.eintrag in modell.ziel.bereich.eintraege())
            assertTrue(modell.id, modell.ziel.eintrag.verlinkbar && modell.inhalt.eintrag.modell != null)
            if (modell.id != "ANLEIHE" && modell.id != "MARK") {
                assertEquals(modell.inhalt, modell.ziel)
                assertTrue(modell.id, modell.inhalt.eintrag.symbol != null || modell.inhalt.eintrag.piktogramm != null)
            }
        }
        for (k in WirtschaftsGraph.alleKnoten.values) {
            assertTrue(k.id, k.rahmen.left >= 0 && k.rahmen.top >= 0 &&
                k.rahmen.right <= WirtschaftsGraph.groesse.width && k.rahmen.bottom <= WirtschaftsGraph.groesse.height)
            assertTrue(k.id, WirtschaftsGraph.alleKnoten.values.none { it != k && it.rahmen.overlaps(k.rahmen) })
        }
    }

    @Test
    fun zweiWarenkoerbeVersorgenAlleFuenfStandorte() {
        val plan = WirtschaftsGraph
        assertEquals(51, plan.alleKnoten.size)
        assertEquals(2, plan.versorgung.size)
        fun pruefen(waren: List<String>, erwartet: Map<String, Int>) {
            val korb = plan.koerbe.single { it.modelle.map { m -> m.id } == waren }
            assertTrue(korb.warenkorb)
            val wege = plan.versorgung.getValue(korb)
            assertEquals(erwartet, wege.associate { it.nach.id to it.menge })
            for (weg in wege) {
                assertTrue(korb.rahmen.right < weg.nach.rahmen.left)
                assertEquals(BauteilTyp.valueOf(weg.nach.id).verbrauch,
                    waren.associate { Rohstoff.valueOf(it) to weg.menge })
            }
        }
        val bahn = listOf("NAHRUNG", "KOHLE")
        pruefen(bahn, mapOf("BAHNHOF" to 1, "GROSSBAHNHOF" to 2, "HAUPTBAHNHOF" to 3))
        pruefen(bahn + "SCHWEROEL", mapOf("HAFEN" to 1, "GROSSHAFEN" to 2))
    }

    @Test
    fun uebersichtZeigtDieRichtigenMengenFuerErtragRezeptzutatenUndVersorgung() {
        val erwartet = buildSet {
            for (typ in BauteilTyp.entries) {
                for ((ware, menge) in typ.ertrag) add(Triple(typ.name, ware.name, menge))
                for (rezept in typ.rezepte) {
                    for ((ware, menge) in rezept.verbrauch) add(Triple(ware.name, typ.name, menge))
                }
            }
            for (typ in KriegsEinheitTyp.entries) {
                add(Triple(typ.bewegungsRohstoff.name, typ.name, typ.grundkostenJeKante()))
            }
            add(Triple("BOHRINSEL", "ROHOEL", Bohrinsel.ROHOEL_JE_PROZUG))
            add(Triple("DIESEL", "LASTKRAFTWAGEN", 1))
            add(Triple("NAHRUNG", "PYROMANE", 1))
        }
        val pfeile = WirtschaftsGraph.pfeile.filter { it.menge != null }
        assertEquals(erwartet, pfeile.flatMap { pfeil ->
            pfeil.von.modelle.map { Triple(it.id, pfeil.nach.id, pfeil.menge) }
        }.toSet())
        assertEquals(51, pfeile.size)
        assertEquals(22, pfeile.count { it.art == WirtschaftsFluss.ERTRAG })
        assertEquals(17, pfeile.count { it.art == WirtschaftsFluss.EINSATZ })
        assertEquals(12, pfeile.count { it.art == WirtschaftsFluss.VERSORGUNG })
        assertTrue(WirtschaftsGraph.versorgung.values.flatten().all {
            BauteilTyp.valueOf(it.nach.id).art == BauteilArt.VERWALTUNGSSTANDORT
        })
        assertTrue(WirtschaftsGraph.pfeile.filter { it.art != WirtschaftsFluss.VERSORGUNG && it != WirtschaftsGraph.holzzufuhr }
            .all { it.von.rahmen.right < it.nach.rahmen.left })
    }

    @Test
    fun kohlewerkErhaeltHolzVonAussenUndTeiltDenKohlepfeilMitDerMine() {
        val plan = WirtschaftsGraph
        val mine = plan.knoten.getValue("KOHLEMINE")
        val werk = plan.knoten.getValue("SYNTHETIK_KOHLEWERK")
        val oel = plan.knoten.getValue("OELFOERDERUNG")
        val stamm = plan.knoten.getValue("STAMM")
        assertEquals(mine.mitte.x, werk.mitte.x)
        assertEquals(oel.mitte.x, werk.mitte.x)
        assertTrue(mine.rahmen.bottom < werk.rahmen.top && werk.rahmen.bottom < oel.rahmen.top)
        assertEquals(plan.knoten.getValue("SYNTHETIK_RAFFINERIE").mitte.y, werk.mitte.y)
        assertEquals(WirtschaftsPfeil(stamm, werk, WirtschaftsFluss.EINSATZ, 1), plan.holzzufuhr)
        assertTrue(plan.holzzufuhr !in plan.produktion)
        assertEquals(setOf(mine, werk), plan.kohleEingang.quellen)
        assertEquals(mapOf(plan.knoten.getValue("KOHLE") to 1), plan.kohleEingang.ziele)
        assertTrue(plan.kohleEingang.abzweigX > werk.rahmen.right)
        assertTrue(plan.produktion.none { it.nach.id == "KOHLE" })
    }

    @Test
    fun brauereiStehtMittigZwischenBaeckereiUndMetzgerei() {
        val plan = WirtschaftsGraph
        val betriebe = listOf("BAECKER", "BRAUEREI", "METZGER").map(plan.knoten::getValue)
        assertEquals(listOf("Bäckerei", "Brauerei", "Metzgerei"), betriebe.map { it.modelle.single().titel })
        assertEquals(1, betriebe.map { it.mitte.x }.distinct().size)
        assertTrue(betriebe.zipWithNext().all { (oben, unten) -> oben.rahmen.bottom < unten.rahmen.top })
        assertEquals((betriebe.first().mitte.y + betriebe.last().mitte.y) / 2f, betriebe[1].mitte.y)
        assertEquals(plan.nahrung.mitte.y, betriebe[1].mitte.y)
        val reihen = listOf(
            listOf("ACKERBAU", "GETREIDE", "WINDMUEHLE", "MEHL"),
            listOf("FLEISCH", "NAHRUNG"),
            listOf("WOLLE", "ANGLER", "FISCH"),
        )
        for ((betrieb, reihe) in betriebe.zip(reihen)) {
            for (id in reihe) assertEquals(id, betrieb.mitte.y, plan.knoten.getValue(id).mitte.y)
        }
        val luecken = (betriebe + plan.knoten.getValue("STAHL")).zipWithNext { oben, unten ->
            unten.rahmen.top - oben.rahmen.bottom
        }
        assertEquals(1, luecken.distinct().size)
        assertEquals(betriebe.toSet(), plan.produktion.filter { it.nach == plan.nahrung }.map { it.von }.toSet())
    }

    @Test
    fun fleischUndFischTeilenEinenEingangMitEinerMengenangabe() {
        val plan = WirtschaftsGraph
        val eingang = plan.metzgerEingang
        assertEquals(setOf("FLEISCH", "FISCH"), eingang.quellen.map { it.id }.toSet())
        assertTrue(eingang.wege.all { it.art == WirtschaftsFluss.EINSATZ })
        assertEquals(mapOf("METZGER" to 1), eingang.ziele.mapKeys { it.key.id })
        assertTrue(plan.produktion.none { it.nach.id == "METZGER" })
        assertEquals(2, plan.produktion.count { it.nach.id == "STAHLFABRIK" })
    }

    @Test
    fun raffinerienTeilenSichJeErzeugnisEineMengenangabeProLauf() {
        val plan = WirtschaftsGraph
        val ausgang = plan.raffinerieAusgang
        assertEquals(setOf("RAFFINERIE", "SYNTHETIK_RAFFINERIE"), ausgang.quellen.map { it.id }.toSet())
        assertTrue(ausgang.wege.all { it.art == WirtschaftsFluss.ERTRAG })
        assertEquals(mapOf("SCHWEROEL" to 1, "DIESEL" to 2), ausgang.ziele.mapKeys { it.key.id })
        val (oben, unten) = requireNotNull(ausgang.verbindung)
        assertEquals(plan.knoten.getValue("SYNTHETIK_RAFFINERIE").rahmen.bottomCenter, oben)
        assertEquals(plan.knoten.getValue("RAFFINERIE").rahmen.topCenter, unten)
        assertEquals(oben.x, unten.x)
        assertTrue(oben.y < ausgang.mitteY && ausgang.mitteY < unten.y)
        assertTrue(ausgang.quellen.all { it.rahmen.right < ausgang.abzweigX })
        assertTrue(ausgang.abzweigX < ausgang.geradeAbX)
        assertNull(plan.metzgerEingang.verbindung)
        assertTrue(plan.produktion.none { it.von in ausgang.quellen })
        assertEquals(mapOf("ROHOEL" to 2, "KOHLE" to 3), plan.produktion
            .filter { it.nach in ausgang.quellen }.associate { it.von.id to it.menge })
        assertEquals(setOf("SCHWEROEL" to "KRIEGSSCHIFF", "DIESEL" to "PANZER", "DIESEL" to "LASTKRAFTWAGEN"), plan.produktion
            .filter { it.von in ausgang.ziele }.map { it.von.id to it.nach.id }.toSet())
    }

    @Test
    fun verarbeiterUndErzeugnisseStehenJeweilsInEinerSpalte() {
        val zeilen = listOf("WINDMUEHLE" to "MEHL", "ANGLER" to "FISCH", "STAHLFABRIK" to "STAHL",
            "SYNTHETIK_RAFFINERIE" to "SCHWEROEL", "RAFFINERIE" to "DIESEL", "ZIEGELBRENNER" to "ZIEGEL",
            "SCHREINER" to "BRETTER")
        val knoten = WirtschaftsGraph.knoten
        assertEquals(1, zeilen.map { knoten.getValue(it.first).mitte.x }.distinct().size)
        assertEquals(1, zeilen.map { knoten.getValue(it.second).mitte.x }.distinct().size)
        for ((betrieb, ware) in zeilen) assertEquals(knoten.getValue(betrieb).mitte.y, knoten.getValue(ware).mitte.y)
    }

    @Test
    fun bohrturmUndBohrinselTeilenEinenKnotenUndEinenPfeilZuRohoel() {
        val pfeil = WirtschaftsGraph.produktion.single { it.nach.id == "ROHOEL" }
        assertEquals(setOf("BOHRINSEL", "BOHRTURM"), pfeil.von.gruppe.ziele.map { it.eintrag.id }.toSet())
        assertEquals(1, pfeil.menge)
        assertEquals(pfeil.von.mitte.y, pfeil.nach.mitte.y)
    }

    @Test
    fun holzUndBankTeilenDieZeileUnterDerLehmproduktion() {
        val knoten = WirtschaftsGraph.knoten
        val zeile = listOf("FOERSTER", "STAMM", "SCHREINER", "BRETTER", "ANLEIHE", "GESCHAEFTSBANK", "MARK").map(knoten::getValue)
        assertEquals(knoten.getValue("LEHMINE").mitte.x, zeile[0].mitte.x)
        assertEquals(knoten.getValue("LEHM").mitte.x, zeile[1].mitte.x)
        assertTrue(zeile.first().rahmen.top > knoten.getValue("LEHMINE").rahmen.bottom)
        assertTrue(zeile.zipWithNext().all { (a, b) -> a.mitte.y == b.mitte.y && a.rahmen.right < b.rahmen.left })
    }

    @Test
    fun bankVerbindetAnleihenMitMarkOhneFestenWechselkurs() {
        val plan = WirtschaftsGraph
        val bank = plan.knoten.getValue("GESCHAEFTSBANK")
        val anleihen = plan.knoten.getValue("ANLEIHE")
        val mark = plan.knoten.getValue("MARK")
        val bankziel = bank.modelle.single().ziel
        val ausgabe = bankziel.graph(KatalogGraphArt.WIRTSCHAFTSABLAUF, KatalogBankPhase.AUSGABE)
        assertEquals(ausgabe.verbrauch.single(), anleihen.modelle.single().inhalt)
        assertEquals(ausgabe.ertrag.single(), mark.modelle.single().inhalt)
        assertEquals(bankziel, anleihen.modelle.single().ziel)
        assertEquals(bankziel, mark.modelle.single().ziel)
        assertEquals(setOf(
            WirtschaftsPfeil(anleihen, bank, WirtschaftsFluss.EINSATZ, null),
            WirtschaftsPfeil(bank, mark, WirtschaftsFluss.ERTRAG, null),
        ), plan.produktion.filter { it.menge == null }.toSet())
    }

    @Test
    fun zoomHaeltDenBeruehrtenPlanpunktUndBegrenztDenAusschnitt() {
        val fenster = WirtschaftsGraph.groesse
        val start = WirtschaftsAusschnitt()
        val punkt = WirtschaftsGraph.knoten.getValue("KOHLE").mitte
        val nah = start.bewegen(fenster, punkt, Offset.Zero, 2f)
        assertEquals(punkt, nah.planpunkt(fenster, punkt))
        val delta = Offset(20f, -14f)
        val bewegt = nah.bewegen(fenster, punkt, delta, 1f)
        assertEquals(punkt, bewegt.planpunkt(fenster, punkt + delta))
        assertEquals(start, bewegt.bewegen(fenster, punkt, Offset.Zero, .01f))
        val rand = nah.bewegen(fenster, punkt, Offset(9000f, 9000f), 1f)
        assertEquals(Offset.Zero, rand.planpunkt(fenster, Offset.Zero))
    }

    @Test
    fun katalogeDeckenAlleGebaeudeUndEinheitenAb() {
        val wirtschaft = KatalogBereich.WIRTSCHAFT.eintraege()
        assertEquals(
            BauteilTyp.entries.filter { it.art == BauteilArt.WIRTSCHAFTSREGION && it != BauteilTyp.LAGER }.map { it.name }.toSet() + "BOHRINSEL",
            wirtschaft.map { it.id }.toSet(),
        )
        assertEquals(
            BauteilTyp.entries.filter { it.art != BauteilArt.WIRTSCHAFTSREGION || it == BauteilTyp.LAGER }.map { it.name }.toSet() + "LASTKRAFTWAGEN",
            KatalogBereich.INFRASTRUKTUR.eintraege().map { it.id }.toSet(),
        )
        assertEquals(
            KriegsEinheitTyp.entries.map { it.name }.toSet() + setOf("PYROMANE", "BELAGERUNG", "WIRTSCHAFTSTRENNUNG"),
            KatalogBereich.MILITAER.eintraege().map { it.id }.toSet(),
        )
        assertEquals(de.teutonstudio.zentralbank.R.drawable.wirtschaftseinheit_bohrinsel,
            wirtschaft.single { it.id == "BOHRINSEL" }.symbol)
        for (bereich in KatalogBereich.entries) {
            val eintraege = bereich.eintraege()
            assertEquals(eintraege.size, eintraege.distinctBy { it.id }.size)
            assertTrue(eintraege.all { (it.symbol != null) xor (it.piktogramm != null) })
        }
    }

    @Test
    fun ritterUndPyromaneErklaerenFriedlichesAbfangenUndEskorte() {
        val artikel=KatalogBereich.MILITAER.artikel()
        for (id in listOf("RITTER","PYROMANE")) {
            val angaben=artikel.single { it.id==id }.angaben.associate { it.titel to it.text }
            val abfangen=angaben.getValue("Abfangen")
            assertTrue(abfangen.contains("auch im Frieden") && abfangen.contains("1 Nahrung"))
            assertTrue(angaben.getValue("Eskorte").contains("Krieg erklären und abfangen"))
        }
    }

    @Test
    fun truppenvergleichUndRitterverbrauchSindAuffindbar() {
        val artikel = KatalogBereich.entries.flatMap { it.artikel() }
        val truppen = artikel.filter { it.truppentyp != null }
        assertEquals(setOf("RITTER","PANZER","KRIEGSSCHIFF"), truppen.map { it.id }.toSet())
        val ritter = KatalogZiel(KatalogBereich.MILITAER,truppen.single { it.id=="RITTER" })
        val graphen = ritter.graphAbschnitte().associate { it.id to it.graph.verbrauch.map { ziel -> ziel.eintrag.id } }
        assertEquals(listOf("NAHRUNG","NAHRUNG","WOLLE","EISEN"),graphen["BAUKOSTEN"])
        assertEquals(listOf("NAHRUNG"),graphen["NUTZUNGSKOSTEN"])
        assertTrue(truppen.all { it.passtZu("Sieg und Verluste") && it.passtZu("Truppengröße") })
    }

    @Test
    fun katalogVerwendetDiePassendenSpielbrettModelle() {
        val erwartet = BauteilTyp.entries.associate { it.name to SpielbrettModellAsset.fuerBauteil(it) } +
            mapOf(
                "BOHRINSEL" to SpielbrettModellAsset.BOHRINSEL,
                "PANZER" to SpielbrettModellAsset.PANZER,
                "PYROMANE" to SpielbrettModellAsset.PYROMANE,
                "LASTKRAFTWAGEN" to SpielbrettModellAsset.LASTKRAFTWAGEN,
                "KRIEGSSCHIFF" to SpielbrettModellAsset.KRIEGSSCHIFF,
                "BELAGERUNG" to null,
                "WIRTSCHAFTSTRENNUNG" to null,
            ) + Rohstoff.entries.associate { it.name to SpielbrettModellAsset.fuerRohstoff(it) }
        val vorhanden = KatalogBereich.entries.flatMap { it.eintraege() }.associate { it.id to it.modell }
        assertEquals(erwartet, vorhanden)
    }

    @Test
    fun alleRohstoffeHabenEinenAnklickbarenKatalogeintrag() {
        val eintraege = KatalogBereich.ROHSTOFFE.eintraege()
        assertEquals(Rohstoff.entries.map { it.name }, eintraege.map { it.id })
        assertTrue(eintraege.all { it.symbol != null && it.beschreibung.isNotBlank() })
    }

    @Test
    fun graphWiederholtEinheitenUndZeigtNurVorhandeneBetriebsseiten() {
        fun graph(id: String) = KatalogZiel(KatalogBereich.WIRTSCHAFT,
            KatalogBereich.WIRTSCHAFT.eintraege().single { it.id == id }).graph(KatalogGraphArt.WIRTSCHAFTSABLAUF)
        assertEquals(listOf("FLEISCH", "WOLLE"), graph("VIEHHOF").ertrag.map { it.eintrag.id })
        assertEquals("WOLLE", graph("ANGLER").verbrauch.single().eintrag.id)
        assertEquals("FISCH", graph("ANGLER").ertrag.single().eintrag.id)
        assertEquals(listOf("FLEISCH", "FISCH"), graph("METZGER").verbrauch.map { it.eintrag.id })
        assertEquals("NAHRUNG", graph("METZGER").ertrag.single().eintrag.id)
        assertEquals("GETREIDE", graph("ACKERBAU").ertrag.single().eintrag.id)
        assertEquals("GETREIDE", graph("WINDMUEHLE").verbrauch.single().eintrag.id)
        assertEquals(listOf("MEHL", "MEHL"), graph("WINDMUEHLE").ertrag.map { it.eintrag.id })
        assertEquals(listOf("MEHL", "MEHL"), graph("BAECKER").verbrauch.map { it.eintrag.id })
        assertEquals(listOf("NAHRUNG", "NAHRUNG", "NAHRUNG"), graph("BAECKER").ertrag.map { it.eintrag.id })
        val metzger = KatalogZiel(KatalogBereich.WIRTSCHAFT,
            KatalogBereich.WIRTSCHAFT.eintraege().single { it.id == "METZGER" })
        val rezepte = metzger.graphAbschnitte().drop(1)
        assertEquals(listOf("FLEISCH", "FISCH"), rezepte.map { it.graph.verbrauch.single().eintrag.id })
        assertTrue(rezepte.all { it.graph.ertrag.single().eintrag.id == "NAHRUNG" })
        val raffinerie = graph("RAFFINERIE")
        assertEquals(listOf("ROHOEL", "ROHOEL"), raffinerie.verbrauch.map { it.eintrag.id })
        assertEquals(listOf("DIESEL", "DIESEL", "SCHWEROEL"), raffinerie.ertrag.map { it.eintrag.id })
        assertTrue(graph("FOERSTER").verbrauch.isEmpty())
        assertEquals("STAMM", graph("FOERSTER").ertrag.single().eintrag.id)
        assertEquals("STAMM", graph("SCHREINER").verbrauch.single().eintrag.id)
        assertEquals(listOf("BRETTER", "BRETTER"), graph("SCHREINER").ertrag.map { it.eintrag.id })
        assertEquals(listOf("ROHOEL"), graph("BOHRINSEL").ertrag.map { it.eintrag.id })
    }

    @Test
    fun rohstoffZeigtProduzentenUndNutzerJeweilsEinmal() {
        fun graph(rohstoff: Rohstoff, art: KatalogGraphArt = KatalogGraphArt.VARIABLE_KOSTEN) = KatalogZiel(KatalogBereich.ROHSTOFFE,
            KatalogBereich.ROHSTOFFE.eintraege().single { it.id == rohstoff.name }).graph(art)
        val rohoel = graph(Rohstoff.ROHOEL)
        assertEquals(listOf("BOHRTURM", "BOHRINSEL"),
            graph(Rohstoff.ROHOEL, KatalogGraphArt.FIXKOSTEN).produzenten.map { it.eintrag.id })
        assertTrue(rohoel.produzenten.isEmpty())
        assertEquals(listOf("RAFFINERIE"), rohoel.nutzer.map { it.eintrag.id })
        val diesel = graph(Rohstoff.DIESEL)
        assertEquals(listOf("RAFFINERIE", "SYNTHETIK_RAFFINERIE"), diesel.produzenten.map { it.eintrag.id })
        assertEquals(listOf("LASTKRAFTWAGEN", "PANZER"), diesel.nutzer.map { it.eintrag.id })
        val bretter = graph(Rohstoff.BRETTER, KatalogGraphArt.BAUKOSTEN).nutzer.map { it.eintrag.id }
        assertTrue("BAHNHOF" in bretter)
        assertEquals(bretter, bretter.distinct())
    }

    @Test
    fun rohstoffKostenZeigenNurZugehoerigeProduzentenUndVerbraucher() {
        val kohle = KatalogZiel(KatalogBereich.ROHSTOFFE,
            KatalogBereich.ROHSTOFFE.eintraege().single { it.id == Rohstoff.KOHLE.name })
        val fix = kohle.graph(KatalogGraphArt.FIXKOSTEN)
        val variabel = kohle.graph(KatalogGraphArt.VARIABLE_KOSTEN)
        val bau = kohle.graph(KatalogGraphArt.BAUKOSTEN)
        assertEquals(listOf("BAHNHOF", "GROSSBAHNHOF", "HAUPTBAHNHOF", "HAFEN", "GROSSHAFEN"), fix.nutzer.map { it.eintrag.id })
        assertEquals(listOf("STAHLFABRIK", "SYNTHETIK_RAFFINERIE"), variabel.nutzer.map { it.eintrag.id })
        assertTrue(bau.nutzer.isEmpty())
        assertEquals(listOf("KOHLEMINE"), fix.produzenten.map { it.eintrag.id })
        assertEquals(listOf("SYNTHETIK_KOHLEWERK"), variabel.produzenten.map { it.eintrag.id })
        assertTrue(bau.produzenten.isEmpty())
        fun abschnitte(rohstoff: Rohstoff) = KatalogZiel(KatalogBereich.ROHSTOFFE,
            KatalogBereich.ROHSTOFFE.eintraege().single { it.id == rohstoff.name }).graphAbschnitte()
        val nahrung = abschnitte(Rohstoff.NAHRUNG).associate { it.id to it.graph }
        assertEquals(setOf("FIXKOSTEN", "VARIABLE_KOSTEN", "BAUKOSTEN"), nahrung.keys)
        assertEquals("PYROMANE", nahrung.getValue("BAUKOSTEN").nutzer.single().eintrag.id)
        assertEquals(setOf("METZGER", "BAECKER", "BRAUEREI"), nahrung.getValue("VARIABLE_KOSTEN").produzenten.map { it.eintrag.id }.toSet())
        assertTrue(nahrung.getValue("FIXKOSTEN").produzenten.isEmpty())
        val lehm = abschnitte(Rohstoff.LEHM).associate { it.id to it.graph }
        assertEquals(setOf("FIXKOSTEN", "VARIABLE_KOSTEN"), lehm.keys)
        assertEquals("LEHMINE", lehm.getValue("FIXKOSTEN").produzenten.single().eintrag.id)
        assertEquals("ZIEGELBRENNER", lehm.getValue("VARIABLE_KOSTEN").nutzer.single().eintrag.id)
        val ziegel = abschnitte(Rohstoff.ZIEGEL).associate { it.id to it.graph }
        assertEquals("ZIEGELBRENNER", ziegel.getValue("VARIABLE_KOSTEN").produzenten.single().eintrag.id)
        assertTrue(ziegel.getValue("BAUKOSTEN").produzenten.isEmpty())
        val erwartet = KatalogBereich.entries.filter { it != KatalogBereich.ROHSTOFFE }.flatMap { it.eintraege() }
            .filter { eintrag -> eintrag.rohstoffe.any { it.art == KatalogRohstoffArt.BAU && Rohstoff.ZIEGEL in it.mengen } }
            .map { it.id }
        assertEquals(erwartet, ziegel.getValue("BAUKOSTEN").nutzer.map { it.eintrag.id })
    }

    @Test
    fun verwandteBauwerkeUndGleicheRohstoffeTeilenJeEinenKnoten() {
        val nahrung = KatalogZiel(KatalogBereich.ROHSTOFFE,
            KatalogBereich.ROHSTOFFE.eintraege().single { it.id == Rohstoff.NAHRUNG.name })
        val nutzer = nahrung.graph(KatalogGraphArt.FIXKOSTEN).nutzer
        assertEquals(
            listOf(listOf("BAHNHOF", "GROSSBAHNHOF", "HAUPTBAHNHOF"), listOf("HAFEN", "GROSSHAFEN")),
            nutzer.alsKnotengruppen(nahrung).map { gruppe -> gruppe.ziele.map { it.eintrag.id } },
        )
        val stahl = rohstoffZiele.getValue(Rohstoff.STAHL)
        val stahlNutzer = stahl.graph(KatalogGraphArt.BAUKOSTEN).nutzer
        val stahlGruppen = stahlNutzer.alsKnotengruppen(stahl).map { gruppe -> gruppe.gemeinsam.map { it.eintrag.id } }
        assertTrue(listOf("EISENBAHNLINIE", "PANZER") in stahlGruppen)
        assertTrue(listOf("FRACHTSCHIFF", "KRIEGSSCHIFF") in stahlGruppen)
        assertEquals(stahlNutzer.size, stahlGruppen.flatten().size)
        val bahnhof = nutzer.first { it.eintrag.id == "BAHNHOF" }
        assertTrue(nutzer.alsKnotengruppen(bahnhof).any { it.ziele == listOf(bahnhof) })
        val bau = bahnhof.graph(KatalogGraphArt.BAUKOSTEN)
        val gruppen = bau.verbrauch.alsKnotengruppen(bahnhof)
        assertEquals(bau.verbrauch.groupingBy { it.eintrag.id }.eachCount(),
            gruppen.associate { it.gemeinsam.single().eintrag.id to it.ziele.size })
    }

    @Test
    fun bankZeigtAusgabeZinsTilgungUndVerrechnung() {
        val bank = KatalogZiel(KatalogBereich.WIRTSCHAFT,
            KatalogBereich.WIRTSCHAFT.eintraege().single { it.id == BauteilTyp.GESCHAEFTSBANK.name })
        val abschnitte = bank.graphAbschnitte()
        assertEquals(listOf("BAUKOSTEN", "AUSGABE", "ZINS", "TILGUNG", "NEUVERSCHULDUNG"), abschnitte.map { it.id })
        val ausgabe = abschnitte[1].graph
        val zins = abschnitte[2].graph
        val tilgung = abschnitte[3].graph
        assertEquals(ausgabe.ertrag, zins.verbrauch)
        assertEquals(bank, zins.ertrag.single())
        assertTrue(abschnitte[1].hinweis!!.contains("Sondervermögen in Mark"))
        assertTrue(abschnitte[2].hinweis!!.contains("Unvermögen"))
        assertTrue(abschnitte[4].hinweis!!.contains("Teiltilgung"))
        assertEquals("Neue Anleihe", abschnitte[4].graph.ertrag.single().eintrag.titel)
        assertEquals(SpielbrettModellAsset.KATALOG_ANLEIHE, ausgabe.verbrauch.single().eintrag.modell)
        assertEquals(SpielbrettModellAsset.KATALOG_MARK, ausgabe.ertrag.single().eintrag.modell)
        assertEquals(ausgabe.ertrag, tilgung.verbrauch)
        assertEquals("Anleihe erlischt", tilgung.ertrag.single().eintrag.titel)
        assertEquals(ausgabe.verbrauch.single().eintrag.modell, tilgung.ertrag.single().eintrag.modell)
        val bau = abschnitte.first().graph
        assertEquals(listOf("BRETTER", "BRETTER", "BRETTER", "ZIEGEL", "ZIEGEL"), bau.verbrauch.map { it.eintrag.id })
        assertTrue(bau.ertrag.isEmpty())
    }

    @Test
    fun lastkraftwagenStehtUnterPanzerUndZeigtNurDenGrundverbrauch() {
        val plan = WirtschaftsGraph
        val lkw = plan.knoten.getValue("LASTKRAFTWAGEN")
        val panzer = plan.knoten.getValue("PANZER")
        assertEquals(panzer.mitte.x, lkw.mitte.x)
        assertTrue(panzer.rahmen.bottom < lkw.rahmen.top)
        assertEquals(WirtschaftsPfeil(plan.knoten.getValue("DIESEL"), lkw, WirtschaftsFluss.EINSATZ, 1),
            plan.produktion.single { it.nach == lkw })
        val ziel = lkw.modelle.single().ziel
        assertEquals(ziel, katalogTreffer("Lastkraftwagen").first().einstieg)
        assertEquals(listOf(listOf("STAHL", "STAHL"), listOf("DIESEL")),
            ziel.graphAbschnitte().map { abschnitt -> abschnitt.graph.verbrauch.map { it.eintrag.id } })
    }

    @Test
    fun panzerNutzungZeigtDenTreibstoffJeGelaende() {
        val panzer = KatalogZiel(KatalogBereich.MILITAER,
            KatalogBereich.MILITAER.eintraege().single { it.id == KriegsEinheitTyp.PANZER.name })
        val abschnitte = panzer.graphAbschnitte()
        assertEquals(listOf("BAUKOSTEN", "SCHIENE", "GELAENDE", "GEBIRGE"), abschnitte.map { it.id })
        val mengen = abschnitte.drop(1).map { (_, _, graph) ->
            assertTrue(graph.verbrauch.all { it.eintrag.id == Rohstoff.DIESEL.name })
            graph.verbrauch.size
        }
        assertEquals(listOf(1, 2, 5), mengen)
    }

    @Test
    fun drehungLaeuftRundUndBegrenztDieNeigungProKnoten() {
        val drehungen = KatalogDrehungen()
        val mitte = drehungen.winkel("mitte")
        val links = drehungen.winkel("links")
        mitte.value = mitte.value.verschoben(horizontal = 20f, vertikal = 100f)
        assertEquals(KatalogBlickwinkel(neigung = 15f, drehung = 8f), mitte.value)
        assertEquals(KatalogBlickwinkel(), links.value)
        mitte.value = mitte.value.verschoben(horizontal = -5f, vertikal = -100f)
        assertEquals(KatalogBlickwinkel(neigung = 65f, drehung = 358f), mitte.value)
    }

    @Test
    fun belagerungZaehltVolleRundenUndZeigtBeideAusgaenge() {
        val gehalten = KatalogSzenario.BELAGERUNG.schritte()
        val aufgehoben = KatalogSzenario.BELAGERUNG.schritte(sperreAufheben = true)
        val dauer = EckGebaeudeTyp.BAHNHOF.belagerungsRunden

        assertEquals(listOf(0, 0) + (1..dauer), gehalten.mapNotNull { it.volleRunden })
        assertEquals(gehalten.take(4), aufgehoben.dropLast(1))
        assertEquals(KatalogStandortStatus.RUINE, gehalten.last().status)
        assertEquals(KatalogStandortStatus.ANGESCHLOSSEN, aufgehoben.last().status)
        assertNull(aufgehoben.last().volleRunden)
        assertEquals(1, aufgehoben.last().blockiert.size)
    }

    @Test
    fun wirtschaftstrennungZeigtUmwegUndZeitpunktDesUebertrags() {
        val schritte = KatalogSzenario.WIRTSCHAFTSTRENNUNG.schritte()
        assertEquals(
            listOf(
                KatalogStandortStatus.ANGESCHLOSSEN,
                KatalogStandortStatus.ANGESCHLOSSEN,
                KatalogStandortStatus.ABGETRENNT,
                KatalogStandortStatus.ABGETRENNT,
                KatalogStandortStatus.ANGESCHLOSSEN,
                KatalogStandortStatus.ANGESCHLOSSEN,
            ),
            schritte.map { it.status },
        )
        assertEquals(setOf(KatalogStrecke.DIREKT), schritte[1].blockiert)
        assertEquals(schritte[3].bestand, schritte[4].bestand)
        assertTrue(schritte.last().bestand.startsWith("Ins Reichslager übertragen"))
    }
}
