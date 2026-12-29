package de.teutonstudio.zentralbank.spielbrett

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.modell.*
import org.junit.Assert.*
import org.junit.Test

class KugelbrettTest {
    private val netz = Kugelnetz.R30
    private val kugeldreiecke = netz.felder.map(::Kugeldreieck)
    private val format = IntSize(1200,800)

    @Test fun mehrereGestenImSelbenBildBehaltenZoomUndDrehung() {
        val kamera=Kugelkamera(BetrachtungsTransformation(),format,netz)
        val status=BetrachtungsTransformationsStatus(kamera.blick)
        repeat(5) {
            status.setze(kamera.mitBlick(status.transformation).geste(Offset.Zero,-3f))
            status.zoome(1.1f,kamera.maxZoom)
        }
        assertEquals(1.61051f,status.zoom,.0001f)
        assertEquals(15f,status.azimutGrad,.001f)
    }

    @Test fun globusDrehtMitDerFingerachseInBeideRichtungen() {
        val kamera=Kugelkamera(BetrachtungsTransformation(neigungGrad=90f),format,netz)
        val mitte=requireNotNull(kamera.pixel(kamera.normal))
        val rechts=(kamera.normal+(kamera.auf kreuz kamera.normal)*.1).normiert()
        val vorher=requireNotNull(kamera.pixel(rechts))-mitte
        for (y in listOf(-1f,1f)) {
            val winkel=drehwinkel(Offset(1f,0f),Offset(0f,y))
            val neu=Kugelkamera(kamera.geste(Offset.Zero,winkel),format,netz)
            val nachher=requireNotNull(neu.pixel(rechts))-mitte
            assertEquals(winkel,drehwinkel(vorher,nachher),.01f)
        }
    }

    @Test fun auswahlFolgtLandkanteUndWasserAuchBeiGeneigterKamera() {
        val feld=netz.felder.first()
        val land=DreieckAuflage(feld.zu3DPosition(),GelaendeDarstellung.getValue(GelaendeTyp.WALD))
        val blick=Kugeldreieck(feld).mitte.kugelBlick(BetrachtungsTransformation(neigungGrad=40f),9f)
        val kamera=Kugelkamera(blick,format,netz)
        val e=Kugelnetz.punkt(feld.ecken().first())
        val boden=Kugelboden(netz,listOf(land))
        val punkte=mutableListOf<GelaendeMeshVektor>()
        kugelLandschaft(boden) { _,mesh -> punkte.addAll(mesh.ecken.map { it.position }) }
        for (wasser in listOf(false,true)) {
            val bild=requireNotNull(kamera.randpixel(e,wasser))
            val strahl=kamera.strahl(bild)
            val p=e*(kamera.radius+if (wasser) KUGEL_WASSER else -GELAENDE_BEVEL_HOEHE)
            assertTrue(p.vektor() in punkte)
            assertEquals(0.0,((p-kamera.auge) kreuz strahl).laenge(),.00001)
        }
    }

    @Test fun tippKnappInnerhalbDesRahmensTrifftAuchSchraegDasGleicheFeld() {
        val f=kugeldreiecke.first()
        val kamera=Kugelkamera(f.mitte.kugelBlick(BetrachtungsTransformation(neigungGrad=35f),9f),format,netz)
        for (wasser in listOf(false,true)) {
            val land=DreieckAuflage(f.feld.zu3DPosition(),GelaendeDarstellung.getValue(GelaendeTyp.EBENE))
            val boden=Kugelboden(netz,if (wasser) emptyList() else listOf(land))
            for (i in f.punkte.indices) {
                val p=(f.punkte[i]+f.punkte[(i+1)%3])*.495+f.mitte*.01
                val pixel=requireNotNull(kamera.randpixel(p,wasser))
                val t=requireNotNull(boden.treffer(kamera.auge,kamera.strahl(pixel)))
                assertEquals(f.feld,t.position.zuKartenFeld())
            }
        }
    }

    @Test fun vorderseiteUndTrefferStimmenNachSchwenkenUndZoomenUeberein() {
        for (f in kugeldreiecke) assertTrue((f.normale mal f.mitte) > .999)
        for (f in kugeldreiecke.filterIndexed { i,_ -> i % 107 == 0 }) {
            for (neigung in listOf(38f,90f)) {
                val blick = f.mitte.kugelBlick(BetrachtungsTransformation(neigungGrad=neigung),8f)
                val k = Kugelkamera(blick,format,netz)
                val pixel = requireNotNull(k.pixel(f.mitte))
                assertEquals(600f,pixel.x,.01f)
                assertEquals(400f,pixel.y,.01f)
                assertNull(k.pixel(f.mitte * -1.0))
                val treffer = requireNotNull(kugelTreffer(k.auge,k.strahl(pixel),netz))
                assertEquals(f.feld,treffer.position.zuKartenFeld())
                assertEquals(KartenOrt.Feld(f.feld),treffer.zuKartenOrt(KartenZielModus.FELD))
                for (i in 0..2) {
                    val p = (f.punkte[i]*.95 + f.mitte*.05).normiert()
                    val t = requireNotNull(kugelTreffer(k.auge,k.strahl(requireNotNull(k.pixel(p))),netz))
                    assertEquals(KartenOrt.Ecke(f.feld.ecken()[i]),t.zuKartenOrt(KartenZielModus.ECKE))
                }
            }
        }
    }

    @Test fun trefferSucheErreichtJedesFeldAuchAnDenGrundflaechengrenzen() {
        for (f in kugeldreiecke) {
            val t = kugelTreffer(f.mitte * (3*netz.radius.toDouble()), f.mitte * -1.0,netz)
            assertEquals(f.feld, t?.position?.zuKartenFeld())
        }
    }

    @Test fun drehenUeberBeidePoleUndKeinTrefferImAll() {
        var kamera = Kugelkamera(BetrachtungsTransformation(),format,netz)
        assertNull(kugelTreffer(kamera.auge,kamera.strahl(Offset.Zero),netz))
        val breitengrade = List(280) {
            kamera = Kugelkamera(kamera.schwenken(Offset(0f,16f)),format,netz)
            assertTrue(kamera.auf.y.isFinite())
            kamera.normal.y
        }
        assertTrue(breitengrade.max() > .999)
        assertTrue(breitengrade.min() < -.999)
    }

    @Test fun modellUndEditorErhaltenKugelfelder() {
        val karte = KartenRessourcen.vorlage("kugel-erde.json")
        val modell = karte.zu3DModell()
        assertTrue(modell.hexagon.kugel)
        assertTrue(modell.feldObjekte.all { it.position.kugel })
        var indizes = 0
        var ecken = 0
        kugelLandschaft(Kugelboden(netz, modell.auflagen)) { _, mesh ->
            indizes += mesh.indizes.size
            ecken += mesh.ecken.size
            assertTrue(mesh.indizes.size <= KUGEL_GRUPPE)
            assertTrue(mesh.ecken.all { (p,n) ->
                p.x.isFinite() && p.y.isFinite() && p.z.isFinite() &&
                    n.x.isFinite() && n.y.isFinite() && n.z.isFinite()
            })
        }
        assertTrue(indizes >= netz.anzahl * 6)
        assertTrue(ecken < indizes)
        val f = karte.landfelder.first().position
        val neu = karte.wendeWerkzeugAn(DreieckTreffer(f.zu3DPosition(),0),KartenWerkzeug.WASSER)
        assertTrue(neu.hexagon.kugel)
        assertFalse(f in neu.landNachPosition)
    }

    @Test fun kameraUndTrefferFolgenDerAuswahlAuchBeimZurueckwechseln() {
        for (groesse in Kugelnetz.entries + netz) {
            val f = Kugeldreieck(groesse.felder.last())
            val blick = f.mitte.kugelBlick(BetrachtungsTransformation(), groesse.seite / 2f)
            val k = Kugelkamera(blick, format, groesse)
            assertEquals(groesse.radius.toDouble(), k.fokus.laenge(), 1e-6)
            val pixel = requireNotNull(k.pixel(f.mitte))
            val t = requireNotNull(kugelTreffer(k.auge, k.strahl(pixel), groesse))
            assertEquals(f.feld, t.position.zuKartenFeld())
            assertTrue(t.abstandZurNaechstenEcke > .37f)
        }
    }

    @Test fun gleichfarbigeKugelTeiltPufferOhneFelderZuVerlieren() {
        var anzahl = 0
        var volleGruppen = 0
        kugelLandschaft(Kugelboden(netz, emptyList())) { _, mesh ->
            assertTrue(mesh.indizes.size <= KUGEL_GRUPPE)
            if (mesh.indizes.size == KUGEL_GRUPPE) volleGruppen++
            anzahl += mesh.indizes.size
            for (i in mesh.indizes.indices step 3) {
                val a = mesh.indizes[i]
                val b = mesh.indizes[i+1]
                val c = mesh.indizes[i+2]
                assertTrue(a != b && b != c && a != c)
            }
        }
        assertEquals(1, volleGruppen)
        assertEquals(netz.anzahl * 3, anzahl)
    }

    @Test fun sichtbereichEnthaeltKugelBeiJederZoomstufe() {
        for (groesse in listOf(format, IntSize(800,1200))) {
            for (zoom in listOf(.35f, 1f, 8f, 100f)) {
                val k = Kugelkamera(BetrachtungsTransformation(zoom=zoom, neigungGrad=8f),groesse,netz)
                assertTrue(k.nah > 0 && k.nah < k.auge.laenge() - netz.radius.toDouble())
                assertTrue(k.fern > k.auge.laenge() + netz.radius.toDouble())
            }
        }
    }
}
