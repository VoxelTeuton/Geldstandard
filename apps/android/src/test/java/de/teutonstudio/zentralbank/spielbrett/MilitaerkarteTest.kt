package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.planung.GeplanteBewegung
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.beobachtung.*
import de.teutonstudio.zentralbank.testdaten.Kuestenprobe
import de.teutonstudio.zentralbank.schnittstelle.erhalteSpielerFarbe
import dev.romainguy.kotlin.math.Float4
import dev.romainguy.kotlin.math.Mat4
import org.junit.Assert.*
import org.junit.Test

class MilitaerkarteTest {
    private val a = SpielerId("a")
    private val b = SpielerId("b")
    private val c = SpielerId("c")
    private val krieg = Konflikt(a, b)
    private val hex = KartenHexagon(radius = 6)
    private val land = hex.felder().map { GelaendeFeld(it, GelaendeTyp.EBENE) }
    private val geo = berechneSpielbrettGeometrie(hex)
    private val spieler = listOf(Spieler(a, "Anna", farbe = SpielerFarbe.BLAU),
        Spieler(b, "Bert", farbe = SpielerFarbe.ORANGE), Spieler(c, "Clara"))
    private val reihenfolge = spieler.map { it.id }

    private fun k(x: Int) = KartenKante.zwischen(KartenEcke(x, 0), KartenEcke(x + 2, 0))
    private fun truppe(id: SpielerId, x: Int) =
        KriegsEinheitBelegung(id.wert, KriegsEinheitTyp.PANZER, id, ort = KartenOrt.Kante(k(x)))
    private fun karte(
        truppen: List<KriegsEinheitBelegung> = listOf(truppe(a, -4), truppe(b, 2)),
        ecken: List<EckBelegung> = emptyList(),
        kanten: List<KantenBelegung> = emptyList(),
    ) = Spielkarte(id = "test", name = "Test", hexagon = hex, gelaendefelder = land,
        belegung = KartenBelegung(ecken, kanten, kriegseinheiten = truppen))

    private fun front(
        karte: Spielkarte = karte(),
        konflikt: Konflikt = krieg,
        schlacht: Landschlacht? = null,
        runde: Int = 7,
    ): Frontverlauf {
        val stand = SpielZustand(spieler = spieler, karte = karte, konflikte = setOf(konflikt),
            letzteLandschlachten = listOfNotNull(schlacht))
        return frontverlaeufe(karte.zu3DModell(), stand.konflikte, runde, MilitaerLage.lokal(stand, karte).daten).single()
    }

    private fun bild(modell: Spielbrett3DModell, lage: MilitaerLage) =
        militaerkarte(modell, geo, geo.gleisplan(modell), lage)

    @Test fun pfadBlickBeruecksichtigtKamerafahrtPerspektiveUndFenstergroesse() {
        val matrix = Mat4(z = Float4(w = -1f), w = Float4())
        val blick = PfadBlick(matrix, 800, 600, .1f)
        val ort = BrettPunkt(1f, -2f)
        val punkt = requireNotNull(blick.punkt(ort, 1f))
        assertEquals(600f, punkt.x, .001f)
        assertEquals(150f, punkt.y, .001f)
        val versetzt = blick.copy(matrix = matrix.copy(w = Float4(x = -1f)))
        assertNotEquals(blick, versetzt)
        assertEquals(400f, versetzt.punkt(ort, 1f)!!.x, .001f)
        assertEquals(300f, blick.copy(breite = 400).punkt(ort, 1f)!!.x, .001f)
        assertNull(blick.punkt(BrettPunkt(1f, -.05f), 1f))
        assertNull(blick.punkt(BrettPunkt(1f, 1f), 1f))
    }

    @Test fun handelsweginfoZeigtDasselbeNetzOhneFrontTruppenringeUndBefehle() {
        val karte = karte(kanten = listOf(KantenBelegung(k(-4), erbautVon = a)))
        val stand = SpielZustand(spieler = spieler, karte = karte, konflikte = setOf(krieg))
        val lage = MilitaerLage.lokal(stand, karte)
        val modell = karte.zu3DModell(spielerReihenfolge = reihenfolge)
        val plan = geo.gleisplan(modell)
        val zug = listOf(GeplanteBewegung(a, KriegsEinheitTyp.PANZER, k(-4), listOf(k(-2))))
        val voll = militaerkarte(modell, geo, plan, lage, zug)
        assertTrue(voll.linien.any { it.art.pfeil })
        assertTrue(voll.linien.any { it.art == LinienArt.GRENZE })
        assertTrue(voll.standorte.any { it.truppenfarbe != null })
        val handel = militaerkarte(modell, geo, plan, lage, zug, modus = PfadModus(handelsnetz = true))
        assertEquals(voll.linien.filter { it.art == LinienArt.GLEIS }, handel.linien)
        assertEquals(lage.farbe(a), handel.linien.single().farbe)
        assertTrue(handel.schraffur.isEmpty())
        assertTrue(handel.standorte.none { it.truppenfarbe != null })
        val gemeinsam = militaerkarte(modell, geo, plan, lage, zug,
            modus = PfadModus(militaer = true, wirtschaft = true, handelsnetz = true))
        assertEquals(voll, gemeinsam)
        val grundkarte = militaerkarte(modell, geo, plan, lage, zug, modus = PfadModus())
        assertTrue(grundkarte.linien.isEmpty())
        assertTrue(grundkarte.standorte.none { it.truppenfarbe != null })
    }

    @Test fun kapitelkriegZeigtEineFrontZwischenRitternBisZumFriedensschluss() {
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),kriege=listOf(Krieg(a,b)),
            truppen=listOf(Truppe(1,a,Fahrzeug.RITTER,KartenEcke(-2,0)),Truppe(2,b,Fahrzeug.RITTER,KartenEcke(2,0))))
        fun linien(stand: Kapitelstand): Boolean {
            val z=SpielZustand(spieler=spieler,karte=karte(truppen=emptyList()),kapitel=stand)
            return bild(z.kapitelbrett(),MilitaerLage.kapitel(z)).linien.any { it.art==LinienArt.GRENZE }
        }
        assertTrue(linien(k))
        assertFalse(linien(k.copy(kriege=emptyList())))
        assertFalse(linien(k.copy(truppen=k.truppen.map { it.copy(mittel=Fahrzeug.PYROMANE) })))
    }

    @Test fun ritterHaeltDenWegZurKuesteAuchGegenDreiGruppenFrei() {
        val ort = KartenEcke(0,0)
        val ufer = KartenKante.zwischen(KartenEcke(-1,-2), KartenEcke(1,-2))
        val strand = angrenzendeFelder(ufer).single { ort in it.ecken() }
        val welt = karte(emptyList()).copy(gelaendefelder = land.filter { it.position.zeile >= -1 })
        assertTrue(welt.istKuestenkante(ufer))
        val gegner = listOf(KartenEcke(-3,2), KartenEcke(4,0), KartenEcke(-1,6))
        val truppen = listOf(Truppe(1,a,Fahrzeug.RITTER,ort)) + gegner.flatMapIndexed { i, ecke ->
            List(if (i == 0) 1 else 3) { Truppe(2+3*i+it,b,Fahrzeug.RITTER,ecke) }
        }
        val k = Kapitelstand(reiche=mapOf(a to Reich(), b to Reich()), kriege=listOf(Krieg(a,b)), truppen=truppen)
        val z = SpielZustand(spieler=spieler, karte=welt, kapitel=k)
        val modell = z.kapitelbrett()
        val lage = MilitaerLage.kapitel(z)
        val front = frontverlaeufe(modell,lage.kriege,0,null,k).single()
        assertFalse(strand in front.niemandsland)
        assertTrue(angrenzendeFelder(ort).none { it in front.niemandsland })
        assertEquals(setOf(a,b),front.grenzen.map { it.spieler }.toSet())

        // Auch die geglätteten Linien dürfen den freien Streifen nicht wieder schließen.
        val mitte = geo.punkt(ort)!!
        val meer = (geo.punkt(ufer.anfang)!! + geo.punkt(ufer.ende)!!) * .5f
        val bereich = minOf(mitte.z,meer.z)..maxOf(mitte.z,meer.z)
        fun kreuzt(p: BrettPunkt, q: BrettPunkt): Boolean {
            if (mitte.x !in minOf(p.x,q.x)..maxOf(p.x,q.x)) return false
            if (p.x == q.x) return maxOf(p.z,q.z) >= bereich.start && minOf(p.z,q.z) <= bereich.endInclusive
            return p.z + (q.z-p.z)*(mitte.x-p.x)/(q.x-p.x) in bereich
        }
        val bild = bild(modell,lage)
        for (linie in bild.linien.filter { it.art == LinienArt.GRENZE })
            assertFalse(linie.punkte.zipWithNext(::kreuzt).any { it })
        for (kontur in bild.schraffur)
            assertFalse((kontur + kontur.first()).zipWithNext(::kreuzt).any { it })
    }

    @Test fun vonBeidenSeitenBewachtesKuestenfeldBleibtUmkaempft() {
        val ort = KartenEcke(0,0)
        val ufer = KartenEcke(1,-2)
        val welt = karte(emptyList()).copy(gelaendefelder = land.filter { it.position.zeile >= -1 })
        val gemeinsam = angrenzendeFelder(ort).filter { ufer in it.ecken() }
        val k = Kapitelstand(reiche=mapOf(a to Reich(), b to Reich()), kriege=listOf(Krieg(a,b)),
            truppen=listOf(Truppe(1,a,Fahrzeug.RITTER,ort),Truppe(2,b,Fahrzeug.RITTER,ufer)))
        val z = SpielZustand(spieler=spieler, karte=welt, kapitel=k)
        val front = frontverlaeufe(z.kapitelbrett(),listOf(krieg),0,null,k).single()
        assertTrue(front.niemandsland.containsAll(gemeinsam))
        assertTrue(front.niemandsland.all { it in welt.landNachPosition })
    }

    @Test fun stegUndMarktplatzBildenAuchOhneTruppenEineLandfront() {
        // Lage von Steg 196 und Marktplatz 15 auf dem Dreiecksraster, um (24,4) verschoben.
        val steg=Bau(196,a,BauteilTyp.HAFEN,ecke=KartenEcke(2,-8))
        val markt=Bau(15,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(-1,6))
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),kriege=listOf(Krieg(a,b)),bauten=listOf(steg,markt))
        val kueste=land.filterNot { it.position.zeile < -4 }
        fun ansicht(stand: Kapitelstand=k, felder: List<GelaendeFeld> = kueste, modus: PfadModus=PfadModus(wirtschaft = true)): Militaerkarte {
            val z=SpielZustand(spieler=spieler,karte=karte(emptyList()).copy(gelaendefelder=felder),kapitel=stand)
            val modell=z.kapitelbrett()
            return militaerkarte(modell,geo,geo.gleisplan(modell),MilitaerLage.kapitel(z),modus=modus)
        }
        val karte=ansicht()
        assertEquals(setOf(SpielerPalette[SpielerFarbe.BLAU.ordinal],SpielerPalette[SpielerFarbe.ORANGE.ordinal]),
            karte.linien.filter { it.art==LinienArt.GRENZE }.map { it.farbe }.toSet())
        assertEquals(karte.linien,ansicht(modus=PfadModus(militaer = true)).linien)
        assertTrue(karte.schraffur.isNotEmpty())
        val grenzen = karte.linien.filter { it.art == LinienArt.GRENZE }
            .flatMap { it.punkte.zipWithNext() }.toSet()
        for (kontur in karte.schraffur) for ((p,q) in (kontur + kontur.first()).zipWithNext()) {
            assertTrue(p == q || p to q in grenzen || q to p in grenzen)
        }
        assertTrue(ansicht(felder=kueste.filterNot { it.position.zeile==0 }).linien.isEmpty())
        assertTrue(ansicht(k.copy(kriege=emptyList())).linien.isEmpty())
        assertTrue(ansicht(k.copy(bauten=listOf(steg.copy(zerstoert=true),markt))).linien.isEmpty())
        assertTrue(ansicht(k.copy(bauten=listOf(steg,markt.copy(ecke=KartenEcke(-3,10))))).linien.isEmpty())
        val vorstoss=k.copy(truppen=listOf(Truppe(224,b,Fahrzeug.RITTER,KartenEcke(-2,4))))
        assertNotEquals(karte.linien,ansicht(vorstoss).linien)
    }

    @Test fun dreiRitterVorVerteidigtemMarktZeigenInBeidenAnsichtenDieselbeFront() {
        val truppen=(1..3).map { Truppe(it,a,Fahrzeug.RITTER,KartenEcke(-3,-6)) } +
            Truppe(4,b,Fahrzeug.RITTER,KartenEcke(2,4))
        val k=Kapitelstand(reiche=mapOf(a to Reich(),b to Reich()),kriege=listOf(Krieg(b,a)),
            bauten=listOf(Bau(22,b,BauteilTyp.BAHNHOF,ecke=KartenEcke(3,6))),truppen=truppen)
        val z=SpielZustand(spieler=spieler,karte=karte(emptyList()),kapitel=k)
        val modell=z.kapitelbrett()
        val lage=MilitaerLage.kapitel(z)
        val wirtschaft=militaerkarte(modell,geo,geo.gleisplan(modell),lage,modus=PfadModus(wirtschaft = true))
        assertEquals(2,wirtschaft.linien.filter { it.art==LinienArt.GRENZE }.map { it.farbe }.distinct().size)
        assertEquals(bild(modell,lage).linien,wirtschaft.linien)
        assertTrue(wirtschaft.standorte.none { it.truppenfarbe!=null })
    }

    @Test fun kapitelmarschZeigtPfeileAuchOhneKlassischeMilitaerlage() {
        val modell=karte().zu3DModell(spielerReihenfolge=reihenfolge)
        val ecken=listOf(KartenEcke(0,0),KartenEcke(2,0),KartenEcke(3,2),KartenEcke(5,2))
        val marsch=Marschweg(ecken,SpielerPalette.first())
        for (modus in listOf(PfadModus(wirtschaft = true), PfadModus(militaer = true))) {
            val bild=militaerkarte(modell,geo,geo.gleisplan(modell),null,modus=modus,marschwege=listOf(marsch))
            val linie=bild.linien.single { it.art.pfeil }
            assertEquals(LinienArt.LANDZUG,linie.art)
            assertEquals(ecken.map { geo.punkt(it) },linie.punkte)
            assertEquals(marsch.farbe,linie.farbe)
        }
    }

    @Test fun pfeileFolgenAllenKantenInZugrichtungUndSpielerfarbe() {
        val karte = karte()
        val modell = karte.zu3DModell(spielerReihenfolge = reihenfolge)
        val lage = MilitaerLage.lokal(SpielZustand(spieler = spieler, karte = karte), karte)
        val plan = geo.gleisplan(modell)
        val route = listOf(k(-6), k(-4), k(-2), k(0))
        val bewegungen = listOf(GeplanteBewegung(a, KriegsEinheitTyp.PANZER, route.first(), route.drop(1)),
            GeplanteBewegung(b, KriegsEinheitTyp.KRIEGSSCHIFF, route.last(), route.dropLast(1).reversed()))
        val pfeile = militaerkarte(modell, geo, plan, lage, bewegungen).linien.filter { it.art.pfeil }
        assertEquals(listOf(LinienArt.LANDZUG, LinienArt.SEEZUG), pfeile.map { it.art })
        assertEquals(listOf(lage.farbe(a), lage.farbe(b)), pfeile.map { it.farbe })
        val mitten = route.map { (geo.punkt(it.anfang)!! + geo.punkt(it.ende)!!) * .5f }
        assertEquals(listOf(mitten, mitten.reversed()), pfeile.map { it.punkte })
        assertTrue(bild(modell, lage).linien.none { it.art.pfeil })
    }

    @Test fun zickzackWirdBegradigtUndDieEndenBleibenAmUrspruenglichenOrt() {
        val ecken = (-5..5).map { x -> KartenEcke(x, if (x % 2 == 0) 0 else 2) }
        val kanten = ecken.zipWithNext { von, bis ->
            val k = KartenKante.zwischen(von, bis)
            FrontKante(k, angrenzendeFelder(k).first(), a, false)
        }
        val pfade = grenzlinien(geo, kanten)
        val innen = kanten.drop(2).dropLast(2).flatMap { pfade.getValue(it.kante) }
        assertTrue(innen.maxOf { it.z } - innen.minOf { it.z } < GRUNDDREIECK_HOEHE * .15f)
        fun ende(rand: FrontKante, ecke: KartenEcke, pfad: List<BrettPunkt>) =
            if (rand.kante.anfang == ecke) pfad.first() else pfad.last()
        for ((i, rand) in kanten.withIndex()) {
            val punkt = ende(rand, ecken[i], pfade.getValue(rand.kante))
            val davor = kanten.getOrNull(i - 1)
            val erwartet = if (davor == null) ende(rand, ecken[i], grenzlinien(geo, listOf(rand)).getValue(rand.kante))
                else ende(davor, ecken[i], pfade.getValue(davor.kante))
            assertEquals(erwartet.x, punkt.x, .00001f)
            assertEquals(erwartet.z, punkt.z, .00001f)
        }
        assertEquals(pfade, grenzlinien(geo, kanten.reversed()))
    }

    @Test fun geschlosseneFrontUmEinFeldUndDieSchraffurHabenDenselbenRand() {
        val feld = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
        val kanten = feld.kanten().map { k -> FrontKante(k, angrenzendeFelder(k).single { it != feld }, a, false) }
        val pfade = grenzlinien(geo, kanten)
        val rand = frontSchraffur(geo, setOf(feld), pfade).single()
        assertEquals(pfade.values.flatten().toSet(), rand.toSet())
        assertTrue(rand.maxOf { it.x } - rand.minOf { it.x } > GRUNDDREIECK_SEITENLAENGE * .15f)
        assertTrue(rand.none { it in geo.dreieck(feld.zu3DPosition()).ecken })
    }

    @Test fun frontSchliesstDieLueckeEntlangDerKuesteMitBeidenFarben() {
        val ecke = KartenEcke(0,0)
        val felder = angrenzendeFelder(ecke).toSet()
        val ufer = felder.flatMap { it.kanten() }.filter { it.anfang != ecke && it.ende != ecke }
        val seiten = ufer.filter { it.anfang.y == it.ende.y }
        assertEquals(2, seiten.size)
        val rand = seiten.associateWith { listOf(geo.punkt(it.anfang)!!, geo.punkt(it.ende)!!) }
        val abschluesse = mutableListOf<Pair<KartenKante,List<BrettPunkt>>>()
        val kontur = frontSchraffur(geo, felder, rand) { seite, punkte -> abschluesse += seite to punkte }.single()
        assertEquals(ufer.flatMap { listOf(geo.punkt(it.anfang),geo.punkt(it.ende)) }.toSet(),kontur.toSet())
        for (seite in seiten) assertEquals(2,abschluesse.count { it.first == seite })
        val abschnitte = (rand.values + abschluesse.map { it.second }).flatMap { it.zipWithNext() }
        assertEquals(6, abschnitte.size)
        for (kante in ufer) {
            val a = geo.punkt(kante.anfang)
            val b = geo.punkt(kante.ende)
            assertTrue(a to b in abschnitte || b to a in abschnitte)
        }
    }

    @Test fun schraffurUndFarblinienFolgenAuchDemBinnenufer() {
        val see = KartenFeld(0,0,DreieckHaelfte.UNTEN)
        val felder = KartenHexagon(radius=2).felder().toSet() - see
        val rand = felder.flatMap { it.kanten() }.distinct().filter { kante ->
            angrenzendeFelder(kante).any { it !in felder && it != see }
        }.associateWith { listOf(geo.punkt(it.anfang)!!, geo.punkt(it.ende)!!) }
        val linien = mutableListOf<List<BrettPunkt>>()
        val konturen = frontSchraffur(geo,felder,rand) { seite,punkte ->
            assertTrue(seite in rand)
            linien += punkte
        }
        val ufer = konturen.single { it.size == 3 }
        assertEquals(see.ecken().map { geo.punkt(it) }.toSet(), ufer.toSet())
        assertEquals((ufer + ufer.first()).zipWithNext(), linien.map { it.first() to it.last() })
    }

    @Test fun nurAnEinerEckeBeruehrendeFrontenBleibenGetrennt() {
        val ecke = KartenEcke(0,0)
        val a = angrenzendeFelder(ecke).first()
        val b = angrenzendeFelder(ecke).first { it.ecken().intersect(a.ecken().toSet()) == setOf(ecke) }
        for (felder in listOf(setOf(a,b),setOf(b,a))) {
            val konturen = frontSchraffur(geo,felder,emptyMap())
            assertEquals(2,konturen.size)
            assertTrue(konturen.all { it.size == 3 })
        }
    }

    @Test fun schraffurSpartInselnAusUndVerbindetKeineGetrenntenAbschnitte() {
        val feld = KartenFeld(0, 0, DreieckHaelfte.UNTEN)
        val ring = feld.ecken().flatMap { angrenzendeFelder(it) }.toSet() - feld
        val konturen = frontSchraffur(geo, ring + KartenFeld(0, 4, DreieckHaelfte.UNTEN), emptyMap())
        assertEquals(3, konturen.size)
        fun flaeche(p: List<BrettPunkt>) = (p + p.first()).zipWithNext { a, b -> a.x * b.z - b.x * a.z }.sum()
        assertEquals(1, konturen.count { flaeche(it) < 0f })
        val streifen = mutableListOf<List<BrettPunkt>>()
        schraffurStreifen(konturen) { streifen.add(it) }
        assertTrue(streifen.all { it.size == 4 && flaeche(it) >= 0f })
        assertEquals(konturen.map(::flaeche).sum(), streifen.map(::flaeche).sum(), .001f)
    }

    @Test fun pfadnetzEnthaeltNurEchteAbschnitteMitPfeilenUndFreienStandorten() {
        val start = BrettPunkt(0f, 0f)
        val ziel = BrettPunkt(2f, 0f)
        val marsch = MilitaerLinie(LinienArt.LANDZUG, SpielerPalette.first(), listOf(start, start, ziel))
        val karte = Militaerkarte(listOf(marsch), emptyList(), listOf(
            Standort(start, OBJEKT_BASIS_HOEHE, .41f, SpielerPalette.first()),
            Standort(ziel, OBJEKT_BASIS_HOEHE, .45f, null)))
        // Zwei Aussparungen, drei Striche, drei Pfeillagen, zwei Truppenringe.
        assertEquals(10, karte.pfadnetz().anzahl)
        assertFalse(karte.pfadnetz().hatFront)
        val front = karte.copy(linien = listOf(marsch.copy(art = LinienArt.GRENZE)))
        assertTrue(front.pfadnetz().hatFront)
        assertEquals(7, front.pfadnetz().anzahl)
    }

    @Test fun truppenVerschiebenDieFrontUndWasserTrenntDieSeiten() {
        val anfang = front()
        assertEquals(setOf(a, b), anfang.grenzen.map { it.spieler }.toSet())
        val vorstoss = front(karte(listOf(truppe(a, -2), truppe(b, 2))))
        assertNotEquals(anfang.grenzen, vorstoss.grenzen)
        assertTrue(front(karte(listOf(truppe(a, -10), truppe(b, 8)))).grenzen.isEmpty())
        val inseln = karte().copy(gelaendefelder = land.filter { f -> f.position.ecken().none { it.x == 0 } })
        assertTrue(front(inseln).grenzen.isEmpty())
        assertTrue(front(inseln).niemandsland.isEmpty())
    }

    @Test fun bahnhoefeAlleinBildenEineFrontRuinenNicht() {
        val links = EckBelegung(KartenEcke(-2, 0), EckGebaeudeTyp.HAUPTBAHNHOF, a)
        val rechts = EckBelegung(KartenEcke(2, 0), EckGebaeudeTyp.HAUPTBAHNHOF, b)
        fun mit(ort: EckBelegung) = front(karte(emptyList(), listOf(links, ort)))
        assertTrue(mit(rechts).grenzen.isNotEmpty())
        assertNotEquals(mit(rechts), mit(rechts.copy(zustand = BauwerkZustand.BELAGERT)))
        assertTrue(mit(rechts.copy(zustand = BauwerkZustand.ZERSTOERT, besitzer = null)).grenzen.isEmpty())
    }

    @Test fun letzteSchlachtWirktNurVoruebergehendUndNurImBetroffenenKrieg() {
        val karte = karte(listOf(truppe(a, -2), truppe(b, 2)))
        val ort = KartenKante.zwischen(KartenEcke(2, 0), KartenEcke(1, 2))
        val remis = Landschlacht(krieg.id, SpielerPaar.aus(a, b), ort, 7, null)
        val davor = front(karte)
        val danach = front(karte, schlacht = remis)
        assertTrue(danach.niemandsland.size > davor.niemandsland.size)
        val sieg = remis.copy(sieger = a)
        assertNotEquals(davor, front(karte, schlacht = sieg))
        assertEquals(davor, front(karte, schlacht = sieg, runde = 10))
        assertEquals(davor, front(karte, schlacht = sieg.copy(krieg = KriegId("anderer"))))
    }

    @Test fun buendnisWaffenstillstandUndGetrennteKriege() {
        val bund = krieg.copy(aggressoren = setOf(a, c))
        val ruhe = bund.copy(waffenstillstaende = setOf(SpielerPaar.aus(a, b)))
        assertTrue(front(konflikt = ruhe).grenzen.isEmpty())
        val verbuendete = karte(listOf(truppe(c, -4), truppe(a, 2)))
        assertTrue(front(verbuendete, bund).grenzen.isEmpty())
        val alle = karte(listOf(truppe(a, -6), truppe(c, -2), truppe(b, 2)))
        assertEquals(setOf(b, c), front(alle, ruhe).grenzen.map { it.spieler }.toSet())
        val modell = alle.zu3DModell()
        assertTrue(frontverlaeufe(modell, listOf(krieg.copy(status = KriegsStatus.BEENDET)), 0, null).isEmpty())
        val beide = frontverlaeufe(modell, listOf(Konflikt(a, c), Konflikt(c, b)), 0, null)
        assertEquals(setOf(setOf(a, c), setOf(c, b)), beide.map { it.grenzen.map { k -> k.spieler }.toSet() }.toSet())
    }

    @Test fun geteilteGleiseUndFrontSindLokalUndImWlanGleich() {
        val gleis = k(-4)
        val karte = karte(ecken = listOf(EckBelegung(gleis.anfang, EckGebaeudeTyp.BAHNHOF, a),
            EckBelegung(gleis.ende, EckGebaeudeTyp.BAHNHOF, b)), kanten = listOf(KantenBelegung(gleis, erbautVon = c)))
        val stand = SpielZustand(spieler = spieler, karte = karte, konflikte = setOf(krieg))
        val modell = karte.zu3DModell(spielerReihenfolge = reihenfolge, konflikte = stand.konflikte)
        val lokal = bild(modell, MilitaerLage.lokal(stand, karte))
        val sicht = BeobachtungsAuswertung.fuerSpieler(stand, a, mitMilitaer = true)
        val wlan = bild(sicht.karte!!.zu3DModell(spielerReihenfolge = reihenfolge), MilitaerLage.beobachtet(sicht))
        assertEquals(lokal, wlan)
        assertTrue(lokal.linien.any { it.art == LinienArt.GRENZE && it.punkte.size > 2 })
        val spuren = lokal.linien.filter { it.art == LinienArt.GLEIS }
        assertEquals(listOf(-.5f, .5f), spuren.map { it.spur })
        assertEquals(listOf(false, true), spuren.map { it.blockiert })
        assertEquals(listOf(SpielerFarbe.BLAU, SpielerFarbe.ORANGE).map { erhalteSpielerFarbe(it.ordinal) }, spuren.map { it.farbe })
        val frieden = bild(modell, MilitaerLage.lokal(stand.copy(konflikte = emptySet()), karte))
        assertEquals(spuren.map { it.copy(blockiert = false) }, frieden.linien)
    }

    @Test fun offeneGleiseNutzenDenErbauerUndRuinenBleibenGrau() {
        val karte = karte(emptyList(), kanten = listOf(KantenBelegung(k(-2), erbautVon = a),
            KantenBelegung(k(0), BauwerkZustand.ZERSTOERT, erbautVon = a), KantenBelegung(k(2), erbautVon = c)))
        val lage = MilitaerLage.lokal(SpielZustand(spieler = spieler, karte = karte), karte)
        val modell = karte.zu3DModell(spielerReihenfolge = reihenfolge)
        val gleise = bild(modell, lage).linien
        assertEquals(3, gleise.size)
        assertEquals(erhalteSpielerFarbe(SpielerFarbe.BLAU.ordinal), gleise.first().farbe)
        assertEquals(modell.kantenObjekte[1].typ.farbe, gleise[1].farbe)
        assertEquals(erhalteSpielerFarbe(2), gleise.last().farbe)
    }

    @Test fun dieSpurenWechselnInDerKurveNichtDieSeite() {
        val links = KartenEcke(-2, 0)
        val oben = KartenEcke(-1, -2)
        val rechts = KartenEcke(0, 0)
        val karte = karte(emptyList(), listOf(EckBelegung(links, EckGebaeudeTyp.BAHNHOF, a),
            EckBelegung(rechts, EckGebaeudeTyp.BAHNHOF, b)),
            listOf(KantenBelegung(KartenKante.zwischen(links, oben)), KantenBelegung(KartenKante.zwischen(oben, rechts))))
        val lage = MilitaerLage.lokal(SpielZustand(spieler = spieler, karte = karte), karte)
        val gleise = bild(karte.zu3DModell(), lage).linien.filter { it.farbe == lage.farbe(a) }
        assertEquals(2, gleise.size)
        // Beide Kurvenhälften beginnen an der oberen Ecke und laufen von dort auseinander.
        assertEquals(gleise.first().punkte.first(), gleise.last().punkte.first())
        assertTrue(gleise.all { it.punkte.size > 2 })
        assertEquals(-gleise.first().spur, gleise.last().spur)
    }

    @Test fun seewegeBleibenBeiGegenverkehrUndStillstandVollstaendig() {
        val von = k(0).anfang
        val bis = k(2).ende
        val routen = listOf(SeewegBelegung("hin", von, bis, a, FrachtRichtung.A_NACH_B),
            SeewegBelegung("zurueck", von, bis, b, FrachtRichtung.B_NACH_A))
        val haefen = listOf(von, bis).map { EckBelegung(it, EckGebaeudeTyp.HAFEN, a) }
        val wasser = Spielkarte(id = "see", name = "See", hexagon = hex,
            belegung = KartenBelegung(ecken = haefen, seewege = routen))
        val stand = SpielZustand(spieler = spieler, karte = wasser)
        val modell = wasser.zu3DModell()
        val lage = MilitaerLage.lokal(stand, wasser)
        val spuren = bild(modell, lage).linien
        val plan = geo.gleisplan(modell)
        assertEquals(spuren, militaerkarte(modell, geo, plan, lage, modus = PfadModus(handelsnetz = true)).linien)
        assertEquals(2, spuren.size)
        assertTrue(spuren.all { it.art == LinienArt.SEEWEG && !it.blockiert && it.spur == 0f })
        assertEquals(plan.seewege.values.map { abschnitt -> abschnitt.map { it.ort } }.toSet(),
            spuren.map { it.punkte }.toSet())
        val ruhend = wasser.copy(belegung = wasser.belegung.copy(seewege = routen.takeLast(1)))
        val blockiert = bild(ruhend.zu3DModell(), lage).linien
        assertEquals(2, blockiert.size)
        assertTrue(blockiert.all { it.blockiert })
    }

    @Test fun grossHafenMarkiertEinUndAusgehendeFahrtenSowieDieBohrinsel() {
        val mitte = KartenEcke(0, 0)
        val links = KartenEcke(-4, 0)
        val rechts = KartenEcke(4, 0)
        val insel = KartenFeld(2, -3, DreieckHaelfte.UNTEN)
        val strecken = listOf(SeewegBelegung("a", links, mitte, a, FrachtRichtung.A_NACH_B),
            SeewegBelegung("b", mitte, rechts, a, FrachtRichtung.BEIDE))
        val haefen = listOf(links, mitte, rechts).map { EckBelegung(it, EckGebaeudeTyp.GROSSHAFEN, a) }
        val karte = Spielkarte(id = "fracht", name = "Fracht", hexagon = hex,
            belegung = KartenBelegung(ecken = haefen, seewege = strecken))
        val oel = WirtschaftsHandelsweg("öl", KartenOrt.Feld(insel), KartenOrt.Ecke(links),
            karte.kuerzesterWasserweg(links, insel.ecken().first())!!.asReversed(), HandelswegZustand.BLOCKIERT)
        val wege = strecken.map { WirtschaftsHandelsweg(it.id, KartenOrt.Ecke(it.hafenA), KartenOrt.Ecke(it.hafenB),
            karte.kuerzesterWasserweg(it.hafenA, it.hafenB)!!, HandelswegZustand.OFFEN) }
        val inhalt = WirtschaftsBeobachtung(WirtschaftsStand(emptyList(), emptyMap()),
            bohrinseln = listOf(Bohrinsel(insel, a)), handelswege = wege + oel)
        val modell = karte.zu3DModell().mitOffshore(inhalt)
        val plan = geo.gleisplan(modell)
        fun linien(modus: PfadModus, hafen: KartenEcke? = null) =
            militaerkarte(modell, geo, plan, null, modus = modus, hafen = hafen).linien
        assertTrue(modell.eckObjekte.all { KartenAnsicht.MILITAERISCH.zeigt(it.typ) })
        val militaer = PfadModus(militaer = true)
        val fracht = PfadModus(wirtschaft = true)
        val gemeinsam = PfadModus(militaer = true, wirtschaft = true)
        assertEquals(4, linien(militaer).size)
        val wirtschaft = linien(fracht)
        assertEquals(wirtschaft, linien(gemeinsam))
        assertEquals(4 + oel.kanten.size + 1, wirtschaft.size)
        assertTrue(wirtschaft.single { it.punkte.last() == geo.dreieck(insel.zu3DPosition()).mittelpunkt }.blockiert)
        assertEquals(4, linien(militaer, mitte).count { it.art == LinienArt.HAFENAUSWAHL })
        for (modus in listOf(PfadModus(), militaer, fracht, gemeinsam, PfadModus(handelsnetz = true))) {
            val auswahl = linien(modus, links).filter { it.art == LinienArt.HAFENAUSWAHL }
            assertEquals(2, auswahl.count { !it.blockiert })
            assertEquals(oel.kanten.size + 1, auswahl.count { it.blockiert })
        }
        val auswahl = WirtschaftsKartenAuswahl().apply { modus = WirtschaftsModus.HANDELSWEG }
        auswahl.waehle(KartenOrt.Ecke(mitte), inhalt)
        assertEquals(wege, auswahl.hafenwege(inhalt))
        assertNull(auswahl.handelsweg(inhalt))
        auswahl.waehle(KartenOrt.Ecke(links), inhalt)
        assertEquals(listOf(wege.first(), oel), auswahl.hafenwege(inhalt))
        auswahl.waehle(oel.von, inhalt, oel.id)
        assertEquals(oel, auswahl.handelsweg(inhalt))
    }

    @Test fun oelauftragVorUndWaehrendDerFahrtZeigtGenauEinenPfadBisZurPlattform() {
        val s = Kuestenprobe.mitWasseroel()
        val feld = Kuestenprobe.wasserOel
        val hafen = Kuestenprobe.ost
        val auftrag = Oelauftrag(s.flotte.single().id, Kuestenprobe.bruno, feld, hafen, true)
        val stand = s.copy(bohrinseln = listOf(Bohrinsel(feld, auftrag.spieler)), oelauftraege = listOf(auftrag))
        val sicht = BeobachtungsAuswertung.fuerSpieler(stand, auftrag.spieler, mitMilitaer = true)
        val wirtschaft = sicht.wirtschaft!!
        val weg = wirtschaft.handelswege.single { it.von is KartenOrt.Feld }
        assertEquals(HandelswegZustand.OFFEN, weg.zustand)
        val vorher = stand.karte!!.zu3DModell().mitOffshore(wirtschaft)
        val plattform = erstelleBauwerkHoverZiele(vorher, geo, geo.gleisplan(vorher))
            .single { it.typ.modellAsset == SpielbrettModellAsset.BOHRINSEL }
        assertEquals(WASSER_DREIECK_HOEHE, plattform.typ.feldBasisHoehe, .0001f)
        assertEquals(WASSER_DREIECK_HOEHE, plattform.trefferAnfang.y, .0001f)
        assertTrue(plattform.trefferAnfang.y < OBJEKT_BASIS_HOEHE)
        val unterwegs = sicht.karte!!.zu3DModell().mitOffshore(wirtschaft.copy(handelswege =
            listOf(weg.copy(zustand = HandelswegZustand.OELABHOLUNG))))
        assertTrue(vorher.kantenObjekte.none { it.typ.form == SpielObjektForm.FRACHTSCHIFF })
        assertTrue(unterwegs.kantenObjekte.any { it.typ.form == SpielObjektForm.FRACHTSCHIFF })
        fun spuren(modell: Spielbrett3DModell): List<MilitaerLinie> {
            val plan = geo.gleisplan(modell)
            return militaerkarte(modell, geo, plan, null, modus = PfadModus(wirtschaft = true)).linien
        }
        assertEquals(weg.kanten.size + 1, spuren(vorher).size)
        assertEquals(spuren(vorher), spuren(unterwegs))
        assertEquals(geo.dreieck(feld.zu3DPosition()).mittelpunkt, spuren(vorher).last().punkte.last())
    }
}
