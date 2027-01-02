package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.sqrt

class KugelLandschaftTest {
    private val netz = Kugelnetz.R30
    private val hex = KartenHexagon(radius = netz.seite, kugel = true)
    private val leer = KugelBau(Spielbrett3DModell(hex))
    private fun land(f: KartenFeld, typ: GelaendeTyp) = DreieckAuflage(f.zu3DPosition(), GelaendeDarstellung.getValue(typ))
    private fun GelaendeMeshVektor.laenge() = sqrt(x*x + y*y + z*z)

    @Test fun dreiecksrahmenUndKutschenpfadVerwendenExaktDieRandpunkteDesGeländes() {
        val feld=netz.feld(103)
        val kante=feld.kanten().first()
        val route=KantenObjektAuflage(kante,SpielObjektTyp("Kutsche",Color.Red,SpielObjektForm.MARKIERUNG),
            bewegungsRoute=listOf(kante),routenStart=kante.anfang)
        val modell=Spielbrett3DModell(hex,listOf(land(feld,GelaendeTyp.WALD)),kantenObjekte=listOf(route))
        val boden=Kugelboden(netz,modell.auflagen)
        val rand=mutableSetOf<GelaendeMeshVektor>()
        kugelLandschaft(boden) { typ,mesh ->
            if (typ!=Kugelmeer && typ!=Kugelbinnenmeer) rand.addAll(mesh.ecken.slice(3..5).map { it.position })
        }
        val linien=boden.kugellinien(modell,emptyList(),emptyList(),setOf(KartenOrt.Feld(feld)))
        val rahmen=linien.filter { it.auswahl }
        assertEquals(3,rahmen.size)
        assertEquals(rand,rahmen.map { it.a.vektor() }.toSet())
        assertEquals(rand,rahmen.map { it.b.vektor() }.toSet())
        val weg=linien.single { !it.auswahl }
        assertTrue(rahmen.any { setOf(it.a,it.b)==setOf(weg.a,weg.b) })
        val richtung=KartenOrt.Feld(feld).kugelMitte()
        for (zoom in listOf(.6f,1f,3f,8f)) {
            val kamera=Kugelkamera(richtung.kugelBlick(BetrachtungsTransformation(),zoom),IntSize(1200,800),netz)
            assertTrue(linien.all { it.sichtbar(kamera.auge) })
            assertTrue(linien.none { it.sichtbar(kamera.auge * -1.0) })
        }
    }

    @Test fun dieFrontAufDemGlobusZeigtBeideParteienNurImKriegUndAufDerSichtseite() {
        val a = SpielerId("A")
        val b = SpielerId("B")
        val kante = netz.feld(103).kanten().first()
        val modell = Spielbrett3DModell(hex, KartenHexagon(kante.anfang, 5).felder().map { land(it, GelaendeTyp.EBENE) })
        val boden = Kugelboden(netz, modell.auflagen)
        val k = Kapitelstand(kriege=listOf(Krieg(a,b)), truppen=listOf(
            Truppe(1,a,Fahrzeug.RITTER,kante.anfang), Truppe(2,b,Fahrzeug.RITTER,kante.ende)))
        val z = SpielZustand(spieler=listOf(Spieler(a,"Anna",farbe=SpielerFarbe.BLAU),
            Spieler(b,"Bert",farbe=SpielerFarbe.ORANGE)), kapitel=k)
        val front = boden.kugelfront(modell, MilitaerLage.kapitel(z)).linien
        assertEquals(setOf(z.kapitelfarbe(a), z.kapitelfarbe(b)), front.map { it.farbe }.toSet())
        assertTrue(front.pfadnetz().hatFront)
        val auge = Kugelnetz.punkt(kante.anfang) * (netz.radius * 2.0)
        assertTrue(front.all { it.sichtbar(auge) && !it.sichtbar(auge * -1.0) })
        val frieden = z.copy(kapitel=k.copy(kriege=emptyList()))
        assertEquals(Kugelfront(), boden.kugelfront(modell, MilitaerLage.kapitel(frieden)))
    }

    @Test fun frontboegenUndSchraffurTeilenDenRandAuchUeberIkosaederkanten() {
        val a = SpielerId("A")
        val b = SpielerId("B")
        val ort = netz.feld(0).ecken().first()
        val felder = KartenHexagon(ort, 8).felder()
        val andere = KartenHexagon(ort, 4).felder().flatMap { it.ecken() }.maxBy { (Kugelnetz.punkt(it)-Kugelnetz.punkt(ort)).laenge() }
        val modell = Spielbrett3DModell(hex, felder.map { land(it, GelaendeTyp.EBENE) })
        val boden = Kugelboden(netz, modell.auflagen)
        val k = Kapitelstand(kriege=listOf(Krieg(a,b)), truppen=listOf(
            Truppe(1,a,Fahrzeug.RITTER,ort), Truppe(2,b,Fahrzeug.RITTER,andere)))
        val lage = MilitaerLage.kapitel(SpielZustand(spieler=listOf(Spieler(a,"Anna"), Spieler(b,"Bert")), kapitel=k))
        val verlauf = frontverlaeufe(modell,lage.kriege,0,null,k,boden.land.keys).single()
        val front = boden.kugelfront(modell,lage)
        assertTrue(front.schraffur.isNotEmpty())
        assertEquals(verlauf.niemandsland.size,front.schraffur.size)
        assertTrue(front.linien.size > verlauf.grenzen.size)
        val auge = Kugelnetz.punkt(ort) * (netz.radius*2.0)
        val rand = front.schraffur.flatMap { it.rand }.toSet()
        assertTrue(front.linien.count { it.a in rand && it.b in rand } > verlauf.grenzen.size)
        assertTrue(front.schraffur.all { it.sichtbar(auge) && !it.sichtbar(auge * -1.0) })
        val kanten = front.schraffur.flatMap { (_,punkte) ->
            (punkte + punkte.first()).zipWithNext { a,b -> setOf(a,b) }
        }.groupingBy { it }.eachCount()
        val linien = front.linien.map { setOf(it.a,it.b) }.toSet()
        val luecken = kanten.filter { (kante,n) -> n==1 && kante !in linien }
        assertTrue(luecken.isEmpty())
        for (p in rand) assertEquals(netz.radius.toDouble(), p.laenge(), 1e-6)
        assertEquals(front.linien.pfadnetz().anzahl + front.schraffur.sumOf { it.rand.size },
            front.linien.pfadnetz(front.schraffur).anzahl)
    }

    @Test fun truppenringErgaenztDenGemeinsamenFrachtwegAufDemGlobus() {
        val feld = netz.feld(103)
        val kante = feld.kanten().first()
        val route = KantenObjektAuflage(kante, SpielObjektTyp("Kutsche", Color.Red, SpielObjektForm.MARKIERUNG),
            bewegungsRoute = listOf(kante), routenStart = kante.anfang)
        val truppe = EckObjektAuflage(kante.anfang, SpielObjektTyp("Ritter", Color.Blue, SpielObjektForm.PANZER))
        val modell = Spielbrett3DModell(hex, listOf(land(feld, GelaendeTyp.WALD)),
            eckObjekte = listOf(truppe), kantenObjekte = listOf(route))
        val boden = Kugelboden(netz, modell.auflagen)
        fun linien(vararg ebenen: KartenAnsicht) = boden.kugellinien(modell, emptyList(), emptyList(), emptySet(),
            ebenen = KartenEbenen(ebenen.toSet()))
        val wirtschaft = linien(KartenAnsicht.WIRTSCHAFTLICH).single()
        val militaer = linien(KartenAnsicht.MILITAERISCH).single { it.truppenring }
        assertFalse(wirtschaft.truppenring)
        assertEquals(Color.Blue, militaer.farbe)
        assertEquals(listOf(wirtschaft, militaer), linien(*KartenAnsicht.entries.toTypedArray()))
        assertTrue(linien().isEmpty())
    }

    @Test fun nahstufeErgaenztFernstufeOhneDoppelteBaeume() {
        val boden=Kugelboden(netz,listOf(land(netz.feld(0),GelaendeTyp.WALD)))
        val gebiet=boden.ausschnitte().single()
        val zusatz=mutableListOf<Landschaftsdetail>()
        var basis=0
        var gesamt=0
        gebiet.details(boden,leer,false,zusatz) { _,mesh -> basis+=mesh.indizes.size }
        gebiet.details(boden,leer,true) { _,mesh -> gesamt+=mesh.indizes.size }
        assertTrue(zusatz.isNotEmpty())
        assertEquals(gesamt,basis+zusatz.vegetationsMeshes().values.sumOf { it.indizes.size })
        val start=BetrachtungsTransformation(neigungGrad=90f)
        val format=IntSize(1200,800)
        val hoehe=Kugelkamera(start,format,netz).maxZoom*4.5f
        fun kamera(d: Float)=Kugelkamera(gebiet.mitte.kugelBlick(start,hoehe/(d+gebiet.reichweite.toFloat()+2)),format,netz)
        assertEquals(2,kamera(35f).detailstufe(gebiet,1))
        assertEquals(2,kamera(39f).detailstufe(gebiet,2))
        assertEquals(1,kamera(39f).detailstufe(gebiet,1))
        assertEquals(1,kamera(44f).detailstufe(gebiet,2))
    }

    @Test fun meerZeigtAuchAnDenGrenzenDerPufferNachAussen() {
        val welt = Kugelnetz.R60
        var anzahl = 0
        kugelLandschaft(Kugelboden(welt, emptyList())) { typ, mesh ->
            assertEquals(Kugelmeer, typ)
            fun punkt(i: Int) = mesh.ecken[mesh.indizes[i]].position.let {
                Kugelpunkt(it.x.toDouble(), it.y.toDouble(), it.z.toDouble())
            }
            for (i in mesh.indizes.indices step 3) {
                val a = punkt(i)
                val normale = (punkt(i+1) - a) kreuz (punkt(i+2) - a)
                assertTrue((normale mal a) > 0.0)
                anzahl++
            }
        }
        assertEquals(welt.anzahl, anzahl)
    }

    @Test fun innenwasserHatEigeneOberflaecheOhneBrandung() {
        val see = netz.feld(3)
        val inseln = see.kanten().map { k -> land(angrenzendeFelder(k).first { it != see }, GelaendeTyp.EBENE) }
        val boden = Kugelboden(netz, inseln)
        assertEquals(setOf(see), boden.binnen)
        var binnen = 0
        var meer = 0
        kugelLandschaft(boden) { typ, mesh ->
            when (typ) {
                Kugelmeer -> meer += mesh.indizes.size / 3
                Kugelbinnenmeer -> binnen += mesh.indizes.size / 3
                else -> {
                    assertTrue(mesh.ecken.any { it.position.laenge() > netz.radius - .001f })
                    assertTrue(mesh.ecken.any { it.position.laenge() < netz.radius - .09f })
                }
            }
            if (typ == Kugelmeer || typ == Kugelbinnenmeer) {
                for (e in mesh.ecken) assertEquals(netz.radius + KUGEL_WASSER, e.position.laenge(), .0001f)
            }
        }
        assertEquals(1, binnen)
        assertEquals(netz.anzahl - 4, meer)
        val rand = boden.ausschnitte().sumOf { it.details(boden, leer, true) { _,_ -> }?.indizes?.size ?: 0 }
        assertEquals(6 * 36, rand)
    }

    @Test fun keinStrandAufGemeinsamerAbschnittsgrenze() {
        val a = netz.feld(0)
        val b = a.kanten().flatMap(::angrenzendeFelder).first { it.zeile != a.zeile }
        val boden = Kugelboden(netz, listOf(land(a, GelaendeTyp.WALD), land(b, GelaendeTyp.GEBIRGE)))
        val teile = boden.ausschnitte()
        assertEquals(2, teile.size)
        val farben = mutableSetOf<Color>()
        val enden = mutableListOf<List<GelaendeMeshVektor>>()
        for (teil in teile) {
            val kueste = requireNotNull(teil.details(boden, leer, true) { farbe, _ -> farben.add(farbe) })
            assertEquals(2 * 36, kueste.indizes.size)
            enden += kueste.brandung.chunked(7).flatMap { listOf(teil.brandung(it.first().see), teil.brandung(it.last().see)) }
            for (p in kueste.brandung) {
                assertEquals(netz.radius + KUGEL_WASSER + .009f, teil.brandung(p.ufer).laenge(), .0001f)
            }
        }
        // Beide Küstenenden treffen sich auch bei verschiedenen Projektionsebenen.
        assertEquals(2, enden.first().count { p -> enden.last().any { q ->
            GelaendeMeshVektor(p.x - q.x, p.y - q.y, p.z - q.z).laenge() < .00001f
        } })
        assertTrue(Sandfarbe in farben && Klippenfarbe in farben)
        assertTrue(Color(0xFF70452A) in farben)
    }

    @Test fun gebirgskammSchliesstUeberZweiGetrenntGeladeneAbschnitte() {
        val a = netz.feld(0)
        val b = a.kanten().flatMap(::angrenzendeFelder).first { it.zeile != a.zeile }
        val boden = Kugelboden(netz, listOf(land(a, GelaendeTyp.GEBIRGE), land(b, GelaendeTyp.GEBIRGE)))
        val fels = GelaendeDarstellung.getValue(GelaendeTyp.GEBIRGE).farbe
        val teile = boden.ausschnitte().mapIndexed { index, teil ->
            val punkte = mutableSetOf<GelaendeMeshVektor>()
            teil.details(boden, leer, false, uebersicht = index == 0) { farbe, mesh ->
                if (farbe == fels || farbe == Schieferfarbe || farbe == Schneefarbe)
                    mesh.ecken.mapTo(punkte) { it.position }
            }
            punkte
        }
        assertEquals(2, teile.size)
        val gemeinsam = teile.first().filter { p -> teile.last().any { q ->
            GelaendeMeshVektor(p.x - q.x, p.y - q.y, p.z - q.z).laenge() < .00001f
        } }
        assertEquals(5, gemeinsam.size)
        assertEquals(3, gemeinsam.count { it.laenge() > netz.radius })
    }

    @Test fun uebersichtDesGrossenGlobusZeigtKronenUmDasGebaeudeUndBlendetDieRueckseiteAus() {
        val netz = Kugelnetz.R240
        val feld = netz.feld(103)
        val wald = land(feld, GelaendeTyp.WALD)
        val boden = Kugelboden(netz, listOf(wald))
        val teil = boden.ausschnitte().single()
        val bank = FeldObjektAuflage(wald.position, SpielObjektTyp("Bank", Color.White, SpielObjektForm.GESCHAEFTSBANK))
        val modell = Spielbrett3DModell(KartenHexagon(radius = netz.seite, kugel = true), listOf(wald))
        fun kamera(richtung: Kugelpunkt) = Kugelkamera(
            richtung.kugelBlick(BetrachtungsTransformation(), 1f), IntSize(1200, 800), netz)
        assertEquals(KUGEL_UEBERSICHT, kamera(teil.mitte).detailstufe(teil))
        assertEquals(0, kamera(teil.mitte * -1.0).detailstufe(teil))
        fun kronen(bau: KugelBau): Set<GelaendeMeshVektor> {
            val spitzen = mutableSetOf<GelaendeMeshVektor>()
            val kueste = teil.details(boden, bau, false, uebersicht = true) { farbe, mesh ->
                assertEquals(Kronenfarbe, farbe)
                for ((p) in mesh.ecken) if (p.laenge() > netz.radius + .1f) spitzen.add(p)
                assertEquals(spitzen.size * 12, mesh.indizes.size)
            }
            assertNull(kueste)
            return spitzen
        }
        val frei = kronen(KugelBau(modell))
        val bebaut = kronen(KugelBau(modell.copy(feldObjekte = listOf(bank))))
        assertEquals(7, frei.size)
        assertEquals(3, bebaut.size)
        assertTrue(frei.containsAll(bebaut))
    }

    @Test fun waldbewuchsReagiertAufEntfernungUndBauplatz() {
        val f = netz.feld(0)
        val boden = Kugelboden(netz, listOf(land(f, GelaendeTyp.WALD)))
        val teil = boden.ausschnitte().single()
        val bau = KugelBau(Spielbrett3DModell(hex, feldObjekte = listOf(FeldObjektAuflage(f.zu3DPosition(),
            SpielObjektTyp("Bank", Color.White, SpielObjektForm.GESCHAEFTSBANK)))))
        fun staemme(platz: KugelBau, nah: Boolean): Int {
            var n = 0
            teil.details(boden, platz, nah) { farbe, mesh ->
                if (farbe == Color(0xFF70452A)) n += mesh.indizes.size / 12
            }
            return n
        }
        assertEquals(7, staemme(leer, false))
        assertEquals(3, staemme(bau, false))
        assertTrue(staemme(leer, true) >= 10)
        assertTrue(staemme(bau, true) >= staemme(bau, false))
        assertTrue(staemme(bau, true) < staemme(leer, true))
    }

    @Test fun beideVorlagenHabenGueltigeDetailsUndGenauEineBrandungJeMeereskante() {
        for (name in listOf("kugel-erde.json", "kugel-got.json")) {
            val modell = KartenRessourcen.vorlage(name).zu3DModell()
            val bau = KugelBau(modell)
            val boden = Kugelboden(modell.hexagon.kugelnetz, modell.auflagen)
            var saum = 0
            for (teil in boden.ausschnitte()) {
                val kueste = teil.details(boden, bau, true) { _, mesh ->
                    for ((ort, n) in mesh.ecken) {
                        assertEquals(1f, n.laenge(), .0001f)
                        assertTrue(ort.laenge() in (boden.netz.radius - .33f)..(boden.netz.radius + 1.2f))
                    }
                }
                saum += kueste?.indizes?.size ?: 0
            }
            val kanten = boden.land.keys.sumOf { f -> f.kanten().count { k ->
                angrenzendeFelder(k).any { it !in boden.land && it !in boden.binnen }
            } }
            assertEquals(kanten * 36, saum)
        }
    }

    @Test fun nahsichtErreichtAuchPoleUndGrosseGloben() {
        for (netz in Kugelnetz.entries) {
            val f = netz.felder.maxBy { Kugeldreieck(it).mitte.y }
            val boden = Kugelboden(netz, listOf(land(f, GelaendeTyp.WALD)))
            val teil = boden.ausschnitte().single()
            val blick = Kugeldreieck(f).mitte.kugelBlick(BetrachtungsTransformation(), 200f)
            val kamera = Kugelkamera(blick, IntSize(1200, 800), netz)
            assertEquals(2, kamera.detailstufe(teil))
            teil.details(boden, leer, true) { _, mesh ->
                for ((p,n) in mesh.ecken) {
                    assertTrue(p.laenge().isFinite())
                    assertEquals(1f, n.laenge(), .0001f)
                }
            }
        }
    }
}
