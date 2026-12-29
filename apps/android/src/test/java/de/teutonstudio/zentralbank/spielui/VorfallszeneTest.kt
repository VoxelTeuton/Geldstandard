package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.generierung.KartenRessourcen
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogZeilenart
import de.teutonstudio.zentralbank.spielbrett.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class VorfallszeneTest {
    private val id=SpielerId("A")
    private val e=KartenEcke(4,0)
    private val hex=KartenHexagon(radius=5)
    private val f=angrenzendeFelder(e).first()
    private val werk=Bau(1,id,STAHLFABRIK,feld=f,modern=true)
    private val z=SpielZustand(spieler=listOf(Spieler(id,"Anna")),karte=Spielkarte(id="a",name="A",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.WALD) }))

    @Test fun jedesHolzhausHatEineEigeneAnimierteUnfallszene() {
        val namen = forstunfallTypen.map { werk.copy(typ=it,modern=false).modell().forstszene() }
        assertEquals(8,namen.distinct().size)
        for (name in namen) {
            val datei = java.io.File("src/main/assets/ereignisse/$name.glb")
            assertTrue(name,datei.isFile)
            val glb = java.nio.ByteBuffer.wrap(datei.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            val json = String(glb.array(),20,glb.getInt(12),Charsets.UTF_8)
            assertTrue(name,json.contains("Fichte") && json.contains("Stumpf") && json.contains("animations"))
            assertTrue(name,json.contains("Axthieb") && json.contains("Eckstamm"))
        }
    }

    @Test fun bodenVibriertBisZumEinsturzUndKommtZurRuhe() {
        val spur=(0..120).map { bodenversatz(it/30f) }
        assertTrue(spur.all { it.y==0f })
        assertTrue(spur.take(5).all { it.x==0f && it.z==0f })
        assertTrue(spur.subList(12,33).zipWithNext().count { (a,b) -> a.x*b.x<0f }>=7)
        assertTrue(spur.subList(42,76).all { it.x==0f && it.z==0f })
        val nachstoss=spur.subList(76,92).maxOf { kotlin.math.hypot(it.x,it.z) }
        assertTrue(nachstoss in 0.01f..0.04f)
        assertTrue(spur.drop(92).all { it.x==0f && it.z==0f })
    }

    @Test fun ereignisuhrHaeltNachbarnZurueckUndLaesstDasEndbildStehen() {
        val uhr=Ereignisuhr(6f+brandverzug(1))
        fun zeit(ms: Long, i: Int)=uhr.zeit(9000000000L+ms*1000000,brandverzug(i),4f)
        assertEquals(0f,zeit(0,0),.001f)
        assertEquals(0f,zeit(970,1),.001f)
        assertEquals(1.5f,zeit(1500,0),.001f)
        assertEquals(.4f,zeit(1500,1),.001f)
        for (i in 0..1) {
            assertEquals(4f,zeit(7000,i),.001f)
            assertEquals(0f,zeit(7100,i),.001f)
        }
    }

    @Test fun brandErsetztGenauDieGemeldetenBautenMitAllenLagerstufen() {
        val typen=BauteilTyp.entries.filter { it.produktionsArt!=ProduktionsArt.KEINE }+GESCHAEFTSBANK
        val bauten=listOf(false,true).flatMap { modern ->
            typen.map { werk.copy(typ=it,modern=modern) }+
                (1..3).map { werk.copy(typ=LAGER,lagerstufe=it,modern=modern) }
        }
        val dateien=mutableSetOf<String>()
        for (bau in bauten) {
            val ziele=listOf(bau,bau.copy(id=2,feld=angrenzendeFelder(e)[1]))
            val ort=z.ereignisort(ziele,listOf(bau.copy(id=3,feld=angrenzendeFelder(e)[2])))
            val name="brand_"+bau.modell().datei.removeSuffix(".glb")
            for (art in listOf(Vorfallart.WALDBRAND,Vorfallart.SABOTAGE)) {
                assertEquals(listOf(name,name,null),ort.vorfallmodelle(art,ziele))
            }
            if (dateien.add(name)) pruefeAnimation(name)
        }
        assertEquals(28,dateien.size)
        for (name in listOf("waldbrand","funkenflug","feuer","sabotage","brecher","erdbeben")) pruefeAnimation(name)
    }

    @Test fun ausfaelleZeigenDiePassendeAnlageUndEineAbsperrung() {
        for ((beispiel,anzahl) in listOf(Ereignisbeispiel.Minenunglueck to 4,Ereignisbeispiel.Werksunfall to 15)) {
            val typen=beispiel.betriebstypen(true)
            assertEquals(anzahl,typen.size)
            for (typ in typen) {
                val (stand,fall)=beispiel.beispiel(typ,true)
                val ort=stand.ereignisort(fall.betriebe,fall.umgebung)
                val name=ort.vorfallmodelle(fall.art,fall.betriebe).filterNotNull().single()
                assertEquals(fall.art.name.lowercase()+"_"+fall.betriebe.single().modell().datei.removeSuffix(".glb"),name)
                val glb=pruefeAnimation(name)
                val knoten=glb.getValue("nodes").jsonArray.map { it.jsonObject["name"]?.jsonPrimitive?.content }
                assertTrue(name,"Absperrbock" in knoten)
                if (beispiel==Ereignisbeispiel.Minenunglueck) {
                    assertTrue(name,"Stollenbruch" in knoten)
                    val animation=glb.getValue("animations").jsonArray.single().jsonObject
                    assertTrue(name,animation.getValue("channels").jsonArray.any {
                        val ziel=it.jsonObject.getValue("target").jsonObject
                        ziel.getValue("path").jsonPrimitive.content=="rotation" &&
                            knoten[ziel.getValue("node").jsonPrimitive.int]=="Lore"
                    })
                }
            }
        }
    }

    @Test fun bebenFlutUndEinschlagZerlegenNurDenGetroffenenBetrieb() {
        for (beispiel in listOf(Ereignisbeispiel.Erdbeben,Ereignisbeispiel.Flutwelle,Ereignisbeispiel.Asteroideneinschlag)) {
            val dateien=mutableSetOf<String>()
            for (modern in listOf(false,true)) for (typ in beispiel.betriebstypen(modern)) {
                val (stand,fall)=beispiel.beispiel(typ,modern)
                val ziel=fall.betriebe.single()
                val welt=stand.karte!!
                val feld=ziel.feld!!
                assertTrue(typ.name,welt.geeignet(typ,feld))
                val nachbar=ziel.copy(id=3,feld=welt.ereignisfelder(listOf(ziel)).first {
                    it!=feld && it in welt.landNachPosition
                })
                val ort=stand.ereignisort(fall.betriebe,listOf(nachbar))
                assertEquals(2,ort.gebaeude.count { it.asset==ziel.modell() })
                val (teil,datei)=ort.gebaeude.mapNotNull { teil ->
                    ort.sturzmodell(teil,fall.art,ziel)?.let { teil to it }
                }.single()
                assertEquals(ort.ziele.single(),teil.ort)
                assertEquals(ziel.modell(),teil.asset)
                assertNull(ort.sturzmodell(teil,Vorfallart.WERKSUNFALL,ziel))
                assertEquals(fall.art.name.lowercase()+"_"+teil.asset.datei.removeSuffix(".glb"),datei)
                if (fall.art==Vorfallart.FLUTWELLE) assertNotNull(ort.kueste)
                if (dateien.add(datei)) pruefeAnimation(datei)
            }
            assertEquals(20,dateien.size)
        }
    }

    @Test fun einschlagZeigtDenKraterAufDemBrettUndImGespeichertenUmfeld() {
        val ruine=werk.copy(zerstoert=true,krater=true)
        val stand=z.copy(kapitel=Kapitelstand(bauten=listOf(ruine),reiche=mapOf(id to Reich())))
        val objekt=stand.kapitelbrett().feldObjekte.single().typ
        assertEquals(ObjektDarstellungsZustand.ZERSTOERT,objekt.zustand)
        assertEquals(SpielbrettModellAsset.METEORITENKRATER,objekt.modellAsset)
        assertTrue(objekt.feldAbmessungen().radius>.5f)
        val nachbar=werk.copy(id=2,feld=angrenzendeFelder(e)[1])
        val ort=stand.ereignisort(listOf(nachbar),listOf(ruine))
        assertEquals(objekt.modellAsset,ort.gebaeude.last().asset)
        assertEquals(listOf("asteroideneinschlag_stahlfabrik",null),
            ort.vorfallmodelle(Vorfallart.ASTEROIDENEINSCHLAG,listOf(nachbar)))
        pruefeAnimation("krater")
    }

    private fun pruefeAnimation(name: String): JsonObject {
        val bytes=java.io.File("src/main/assets/ereignisse/$name.glb").readBytes()
        val laenge=java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).getInt(12)
        val glb=Json.parseToJsonElement(String(bytes,20,laenge,Charsets.UTF_8)).jsonObject
        val animation=glb.getValue("animations").jsonArray.single().jsonObject
        val kanaele=animation.getValue("channels").jsonArray.map { it.jsonObject.getValue("target").jsonObject }
        val positionen=kanaele.filter { it.getValue("path").jsonPrimitive.content=="translation" }
        if (name=="sabotage") {
            // Die Schritte und die Fackel folgen dem Rumpf über die Knoten-Hierarchie.
            val knoten=glb.getValue("nodes").jsonArray
            fun JsonObject.name()=knoten[getValue("node").jsonPrimitive.int].jsonObject.getValue("name").jsonPrimitive.content
            assertEquals("Pyromane",positionen.single().name())
            assertTrue(kanaele.any { it.name()=="Fackel" && it.getValue("path").jsonPrimitive.content=="rotation" })
        } else assertTrue(name,positionen.map { it.getValue("node") }.distinct().size>1)
        // Die Gebäude müssen gleichzeitig mit Brecher bzw. Staub zur Ausgangslage zurückkehren.
        val dauer=animation.getValue("samplers").jsonArray.maxOf {
            val index=it.jsonObject.getValue("input").jsonPrimitive.int
            glb.getValue("accessors").jsonArray[index].jsonObject.getValue("max").jsonArray.single().jsonPrimitive.float
        }
        assertEquals(name,4f,dauer,.001f)
        return glb
    }

    @Test fun alteOffeneNaturmeldungBleibtBeimWechselZurIndustrieLesbar() {
        val betrieb=werk.copy(modern=false,typ=FOERSTER)
        val r=Reich(naturmeldung=Naturmeldung(Naturgefahr.WALDBRAND,listOf(betrieb)))
        val stand=z.copy(rundenzähler=3,kapitel=Kapitelstand(Standard.GOLDSTANDARD,mapOf(id to r),
            listOf(betrieb.copy(zerstoert=true))))
        val alt=stand.schadensverlauf(id).single()
        assertEquals(Vorfallart.WALDBRAND,alt.art)
        assertEquals(2,alt.runde)
        assertEquals(listOf(betrieb),alt.betriebe)
    }

    @Test fun buchUndZugplanUnterscheidenMehrereVorfaelleDerselbenRunde() {
        val erster=Vorfall(3,Vorfallart.WALDBRAND,listOf(werk))
        val zweiter=Vorfall(3,Vorfallart.MINENUNGLUECK,listOf(werk.copy(id=42)))
        val reich=Reich(vorfaelle=listOf(erster,zweiter))
        val stand=z.copy(rundenzähler=4,kapitel=Kapitelstand(Standard.GOLDSTANDARD,mapOf(id to reich)))
        val buch=stand.schadensverlauf(id).mitKennungen()
        assertEquals(listOf(erster,zweiter),buch.values.toList())
        assertEquals(buch,stand.zugvorfaelle(id).mitKennungen())
    }

    @Test fun zugplanZeigtNurDieSeitDemLetztenEigenenZugEingetroffenenSchaeden() {
        val alt=Vorfall(1,Vorfallart.WALDBRAND,listOf(werk))
        val aktuell=Vorfall(3,Vorfallart.MINENUNGLUECK,listOf(werk))
        val reich=Reich(vorfaelle=listOf(alt,aktuell))
        val stand=z.copy(rundenzähler=4,kapitel=Kapitelstand(Standard.GOLDSTANDARD,mapOf(id to reich)))
        assertEquals(listOf(aktuell),stand.zugvorfaelle(id))
        assertEquals(listOf(alt,aktuell),stand.schadensverlauf(id))
        assertTrue(stand.copy(rundenzähler=5).zugvorfaelle(id).isEmpty())
    }

    @Test fun goldvorschauZeigtAuchDieGrubeAmStegAusserhalbDerDirektenNachbarschaft() {
        val steg=Bau(170,id,HAFEN,ecke=KartenEcke(0,0))
        val ziel=Bau(36,id,GOLDMINE,feld=angrenzendeFelder(e)[1])
        val amSteg=ziel.copy(id=37,feld=angrenzendeFelder(steg.ecke!!)[5])
        val gruben=listOf(ziel,amSteg,
            ziel.copy(id=38,feld=angrenzendeFelder(e)[3]),ziel.copy(id=39,feld=angrenzendeFelder(e)[4]))
        val fern=ziel.copy(id=40,feld=angrenzendeFelder(KartenEcke(-8,0)).first())
        val k=Kapitelstand(reiche=mapOf(id to Reich()),bauten=gruben+steg+fern)
        val welt=requireNotNull(z.karte)
        assertFalse(amSteg.feld in welt.ereignisfelder(listOf(ziel)))
        val anschluss=k.goldanschluss(welt,ziel,steg)
        val ort=z.copy(kapitel=k).ereignisort(listOf(ziel),anschluss=anschluss)
        val modelle=ort.gebaeude.filter { it.asset==ziel.modell() }
        assertEquals(4,modelle.size)
        assertEquals(gruben.map { ort.felder.getValue(it.feld!!) }.toSet(),modelle.map { it.ort }.toSet())
        assertEquals(ort.felder[ziel.feld],ort.ziele.single())
        assertFalse(fern.feld in ort.felder)
    }

    @Test fun goldanschlussZeigtNurDieTatsaechlichenKantenBisZurGrubenecke() {
        val markt=Bau(2,id,BAHNHOF,ecke=KartenEcke(-6,0))
        val ringe=KartenHexagon(markt.ecke!!,markt.radius).felder().toSet()
        val k=Kapitelstand(reiche=mapOf(id to Reich()),bauten=listOf(markt))
        val welt=requireNotNull(z.karte)
        for (feld in listOf(angrenzendeFelder(markt.ecke!!).first(),angrenzendeFelder(KartenEcke(8,0)).first())) {
            val grube=werk.copy(typ=GOLDMINE,feld=feld)
            val anschluss=k.goldanschluss(welt,grube,markt)
            val ort=z.copy(kapitel=k).ereignisort(listOf(grube),emptyList(),anschluss=anschluss)
            assertTrue(ort.felder.keys.containsAll(ringe))
            assertTrue(ort.gebaeude.any { it.asset==markt.modell() })
            assertEquals(anschluss.pfad.lastIndex>6,ort.uebergaenge.isNotEmpty())
            assertEquals(anschluss.pfad.lastIndex,ort.linien.count { it.hoehe==WEGHOEHE }+ort.uebergaenge.sumOf { it.kanten })
            assertFalse(ort.linien.any { it.bis==ort.ziele.single() })
        }
    }

    @Test fun verkuerzteGoldwegeAufDerKugelBehaltenIhreRichtungVonBeidenSeiten() {
        val welt=KartenRessourcen.vorlage("kugel-erde-60.json").alsSpielkarte()
        val feld=KartenFeld(29,205,DreieckHaelfte.UNTEN,true)
        val grube=Bau(142,id,GOLDMINE,feld=feld)
        val ritter=Truppe(141,id,Fahrzeug.RITTER,feld.ecken().first())
        // Vom nordöstlichen Steg geht es nach links unten, vom nordwestlichen nach rechts unten.
        for ((ecke,richtung) in listOf(941 to -1,3529 to 1)) {
            val steg=Bau(139,id,HAFEN,ecke=KartenEcke(ecke,2,true))
            val k=Kapitelstand(bauten=listOf(steg,grube),truppen=listOf(ritter),
                fahrten=listOf(Fahrt(steg.id,ritter.id,Fahrzeug.KUTSCHE)),reiche=mapOf(id to Reich()))
            val anschluss=k.goldanschluss(welt,grube,steg)
            val ort=z.copy(karte=welt,kapitel=k).ereignisort(listOf(grube),anschluss=anschluss)
            val weg=ort.linien.filter { it.hoehe==WEGHOEHE }
            val sprung=ort.uebergaenge.single()
            assertEquals(8,anschluss.pfad.lastIndex)
            assertEquals(3,weg.size)
            assertEquals(5,sprung.kanten)
            assertEquals(weg[1].bis,sprung.von)
            assertEquals(weg[2].von,sprung.bis)
            assertEquals(ort.gebaeude.single { it.asset==SpielbrettModellAsset.RITTER }.ort,weg.last().bis)
            val schritte=weg.map { it.bis-it.von }+(sprung.bis-sprung.von)+(ort.ziele.single()-sprung.mitte)
            assertTrue("Steg $ecke: $schritte",schritte.all { it.x*richtung>0 && it.z>0 })
        }
    }

    @Test fun kugelvorschauDecktWegUndRitterMitDenselbenNetzeckenAb() {
        val netz=Kugelnetz.R60
        val welt=Spielkarte(id="kugel",name="Kugel",hexagon=KartenHexagon(radius=netz.seite,kugel=true),
            gelaendefelder=netz.felder.map { GelaendeFeld(it,GelaendeTyp.WALD) })
        for (feld in listOf(KartenFeld(21,171,DreieckHaelfte.UNTEN,true),KartenFeld(39,483,DreieckHaelfte.OBEN,true),
            KartenFeld(22,177,DreieckHaelfte.OBEN,true))) {
            val grube=werk.copy(typ=GOLDMINE,feld=feld)
            val innen=feld.ecken().first()
            val start=KartenHexagon(innen,7).felder().flatMap { it.ecken() }.distinct()
                .maxBy { (Kugelnetz.punkt(it)-Kugelnetz.punkt(innen)).laenge() }
            val markt=Bau(2,id,BAHNHOF,ecke=start)
            val pfad=welt.kutschenweg(start,grube,emptySet()).runningFold(start) { p,k ->
                if (p==k.anfang) k.ende else k.anfang
            }
            val ritter=pfad[3]
            val anschluss=Goldanschluss(markt,grube,pfad,listOf(ritter))
            val ort=z.copy(karte=welt).ereignisort(listOf(grube),emptyList(),anschluss)
            val weg=ort.linien.filter { it.hoehe==WEGHOEHE }
            assertEquals(pfad.lastIndex,weg.size)
            assertEquals(weg[2].bis,ort.gebaeude.single { it.asset==SpielbrettModellAsset.RITTER }.ort)
            assertTrue(angrenzendeFelder(ritter).all { it in ort.felder })
            assertTrue(ort.gelaende.isEmpty())
            val raster=Ereignisraster(listOf(ort.felder.keys),pfad)
            val rand=ort.landschaft.flatMap { it.second.ecken }.map { it.position }.map { BrettPunkt(it.x,it.z) }.toSet()
            assertEquals(ort.rand.toSet(),raster.rand.toSet())
            assertTrue(rand.containsAll(ort.rand))
            val kanten=ort.felder.keys.flatMap { it.kanten() }.map {
                raster.punkt(it.anfang) to raster.punkt(it.ende)
            }.toSet()
            assertTrue(ort.linien.all { it.von to it.bis in kanten || it.bis to it.von in kanten })
            assertEquals(raster.weg.zipWithNext(),weg.map { it.von to it.bis })
            assertTrue(ort.wald.isNotEmpty())
        }
    }

    @Test fun naturereignisseBelegenJeEineGanzeZeile() {
        val zeilen=beispielZeilen.groupBy({ it.first },{ it.second })
        val gemeinsam=zeilen.getValue(KatalogZeilenart.DURCHGEHEND).map { it.single() }
        assertEquals(listOf(Ereignisbeispiel.Waldbrand,Ereignisbeispiel.Flutwelle,
            Ereignisbeispiel.Forstunfall,Ereignisbeispiel.Erdbeben,Ereignisbeispiel.Asteroideneinschlag),gemeinsam)
        for (beispiel in gemeinsam) {
            assertFalse(beispiel.modern(startPrimitiv=true))
            assertTrue(beispiel.modern(startPrimitiv=false))
        }
        assertEquals(listOf(Ereignisbeispiel.Brandstiftung,Ereignisbeispiel.Eckenbrand),
            zeilen.getValue(KatalogZeilenart.PAAR).single())
        assertEquals(listOf(Ereignisbeispiel.Werksunfall,Ereignisbeispiel.Minenunglueck),
            zeilen.getValue(KatalogZeilenart.RECHTS).map { it.single() })
    }

    @Test fun buchbeispieleStehenAufPassendenFeldernMitDerEchtenNachbarschaft() {
        val beispiele=Ereignisbeispiel.entries
        assertEquals(Vorfallart.entries.toSet(),beispiele.map { it.art }.toSet())
        for (beispiel in beispiele) for (primitiv in listOf(false,true)) {
            val modern=beispiel.modern(primitiv)
            val (stand,vorfall)=beispiel.beispiel(modern=modern)
            val art=vorfall.art
            val ort=stand.ereignisort(vorfall.betriebe,vorfall.umgebung)
            val uebergriff=beispiel==Ereignisbeispiel.Eckenbrand || beispiel==Ereignisbeispiel.Waldbrand
            assertEquals(if (uebergriff) 2 else 1,vorfall.betriebe.size)
            for ((i,bau) in vorfall.betriebe.withIndex()) {
                assertEquals(modern,bau.modern)
                assertTrue(art.name,stand.karte!!.geeignet(bau.typ,bau.feld!!))
                assertEquals(ort.felder.getValue(bau.feld!!),ort.ziele[i])
            }
            assertEquals(art==Vorfallart.FLUTWELLE,ort.kueste!=null)
            assertTrue(ort.gebaeude.any { it.asset==vorfall.umgebung.single().modell() })
        }
    }

    @Test fun forstunfallZeigtDenFoersterUndDenBewuchsDerUrspruenglichenWaldfelder() {
        val (stand,vorfall)=Ereignisbeispiel.Forstunfall.beispiel(modern=false)
        val ort=stand.ereignisort(vorfall.betriebe,vorfall.umgebung)
        val foerster=ort.gebaeude.single { it.asset==SpielbrettModellAsset.FOERSTER }
        assertEquals(ort.ziele.single(),foerster.ort)
        assertFalse(ort.gelaende.any { it.asset==SpielbrettModellAsset.GELAENDE_WALD })
        val welt=stand.karte!!
        val geometrie=berechneSpielbrettGeometrie(welt.hexagon)
        val brett=geometrie.landschaftsdetails(welt.zu3DModell().auflagen)
        val aussen=ort.felder.filter { (feld,punkt) ->
            welt.landNachPosition[feld]==GelaendeTyp.WALD && punkt.x*punkt.x+punkt.z*punkt.z>4f
        }
        assertTrue(aussen.isNotEmpty())
        for ((feld,punkt) in aussen) {
            val position=feld.zu3DPosition()
            val versatz=punkt-geometrie.dreieck(position).mittelpunkt
            val soll=brett.filter { it.feld==position }.map { it.copy(ort=it.ort+versatz) }
            assertEquals(soll,ort.wald.filter { it.feld==position })
        }
        assertTrue(ort.wald.none { Bauflaeche(foerster.ort,.58f).belegt(it) })
    }

    @Test fun alleDreiKuestenrichtungenZeigenZumAngrenzendenWasser() {
        for (kante in f.kanten()) {
            val wasser=angrenzendeFelder(kante).single { it!=f }
            val welt=z.karte!!
            val stand=z.copy(karte=welt.copy(gelaendefelder=welt.gelaendefelder.filterNot { it.position==wasser }))
            val ort=stand.ereignisort(listOf(werk),emptyList())
            assertEquals(ort.ziele.single(),ort.felder[f])
            val punkt=ort.felder.getValue(wasser)
            val winkel=Math.toRadians(ort.wellenwinkel().toDouble())
            val abstand=kotlin.math.hypot(punkt.x,punkt.z)
            assertEquals(-punkt.x/abstand,kotlin.math.cos(winkel).toFloat(),.0001f)
            assertEquals(punkt.z/abstand,kotlin.math.sin(winkel).toFloat(),.0001f)
            assertEquals(punkt.x/2,ort.kueste!!.x,.0001f)
            assertEquals(punkt.z/2,ort.kueste.z,.0001f)
            assertEquals(punkt,ort.gelaende.single { it.asset==SpielbrettModellAsset.GELAENDE_WASSER }.ort)
            assertTrue(ort.wald.isNotEmpty())
        }
    }

    @Test fun brandAnSechsFeldernUndGebaudeAmRandBehaltenIhreKartenposition() {
        val ziele=angrenzendeFelder(e).mapIndexed { i,feld -> werk.copy(id=i+1,feld=feld) }
        val ort=z.ereignisort(ziele,emptyList())
        for ((i,bau) in ziele.withIndex()) {
            val soll=KartenOrt.Feld(bau.feld!!).brettPunkt(e)
            assertEquals(soll.x,ort.ziele[i].x,.001f)
            assertEquals(soll.z,ort.ziele[i].z,.001f)
        }
        val welt=z.karte!!
        val rand=werk.copy(id=2,feld=hex.felder().first())
        val umgebung=welt.ereignisumgebung(listOf(rand),listOf(werk,rand))
        assertTrue(umgebung.none { it.id==werk.id })
        val ausschnitt=z.ereignisort(listOf(rand),emptyList())
        assertTrue(ausschnitt.felder.keys.all(hex::enthaelt))
        assertTrue(ausschnitt.felder.size<welt.ereignisfelder(listOf(werk)).size)
    }
}
