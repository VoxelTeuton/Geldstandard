package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.auswertung.BeobachtungsAuswertung
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.tan

class SpielbrettModellAssetTest {
    private val sammlung = File("../../assets/3d/spielbrett")

    @Test fun oelanlagenUndLagerstufenStehenAufDemBodenUndPassenInsModellbudget() {
        val modelle = listOf(
            SpielbrettModellAsset.BOHRTURM, SpielbrettModellAsset.BOHRINSEL,
            SpielbrettModellAsset.RAFFINERIE, SpielbrettModellAsset.SYNTHETIK_RAFFINERIE,
            SpielbrettModellAsset.LAGER, SpielbrettModellAsset.LAGER_2, SpielbrettModellAsset.LAGER_3,
        )
        for (modell in modelle) {
            val dreiecke = GlbLeser(File(sammlung, "glb/${modell.datei}")).dreiecke()
            assertTrue(modell.name, dreiecke.size in 1..600)
            val punkte = dreiecke.flatten()
            assertEquals(modell.name, 0f, punkte.minOf { it.y }, .00001f)
            assertEquals(modell.name, modell.hoehe, punkte.maxOf { it.y }, .00001f)
            assertEquals(modell.name, modell.breite, punkte.maxOf { it.x } - punkte.minOf { it.x }, .00001f)
            assertEquals(modell.name, modell.tiefe, punkte.maxOf { it.z } - punkte.minOf { it.z }, .00001f)
        }
    }

    @Test fun muehlenradDrehtSichGleichmaessigUmDieNabeUndDerTurmStehtStill() {
        val glb = GlbLeser(File(sammlung, "glb/windmuehle.glb"))
        val knoten = glb.json.getValue("nodes").jsonArray.map { it.jsonObject }
        val animation = glb.json.getValue("animations").jsonArray.single().jsonObject
        val spur = animation.getValue("channels").jsonArray.single().jsonObject
        val ziel = spur.getValue("target").jsonObject
        val rad = knoten[ziel.getValue("node").jsonPrimitive.int]
        assertEquals("Mühlenrad",rad.getValue("name").jsonPrimitive.content)
        assertEquals("rotation",ziel.getValue("path").jsonPrimitive.content)
        assertEquals(.858f,rad.getValue("translation").jsonArray[1].jsonPrimitive.float,.0001f)
        val sampler = animation.getValue("samplers").jsonArray[spur.getValue("sampler").jsonPrimitive.int].jsonObject
        val zeiten = glb.json.getValue("accessors").jsonArray[sampler.getValue("input").jsonPrimitive.int].jsonObject
        assertEquals(6f,zeiten.getValue("max").jsonArray.single().jsonPrimitive.float,.0001f)
        assertTrue(zeiten.getValue("count").jsonPrimitive.int >= 5)
    }

    @Test fun rindLaeuftVonDerWeideInDenStallUndZurueck() {
        val glb = GlbLeser(File(sammlung, "glb/viehhof.glb"))
        val knoten = glb.json.getValue("nodes").jsonArray.map { it.jsonObject }
        val animation = glb.json.getValue("animations").jsonArray.single().jsonObject
        val wege = animation.getValue("channels").jsonArray.map { it.jsonObject }.filter {
            it.getValue("target").jsonObject.getValue("path").jsonPrimitive.content == "translation"
        }.associate { spur ->
            val ziel = knoten[spur.getValue("target").jsonObject.getValue("node").jsonPrimitive.int]
            val sampler = animation.getValue("samplers").jsonArray[spur.getValue("sampler").jsonPrimitive.int].jsonObject
            ziel.getValue("name").jsonPrimitive.content to glb.vektoren(sampler.getValue("output").jsonPrimitive.int)
        }
        val rind = knoten.single { it.getValue("name").jsonPrimitive.content == "Rind" }
        assertEquals(4, rind.getValue("children").jsonArray.size)
        val weg = wege.getValue("Rind")
        val links = wege.getValue("Tor links")
        val rechts = wege.getValue("Tor rechts")
        assertTrue(weg.first().x > .40f && weg.any { it.z < -.18f && it.x < -.25f })
        assertEquals(weg.first().x, weg.last().x, .0001f)
        assertEquals(weg.first().z, weg.last().z, .0001f)
        assertEquals(0f, links.first().x, .0001f)
        assertEquals(0f, rechts.last().x, .0001f)
        // Hin- und Rückweg kreuzen die Vorderwand genau in der offenen Tormitte.
        val durchgaenge = (1..weg.lastIndex).filter {
            weg[it].x in -0.675f..0.145f && (weg[it-1].z > .015f) != (weg[it].z > .015f)
        }
        assertEquals(2, durchgaenge.size)
        for (i in durchgaenge) {
            assertEquals(-.265f, weg[i].x, .001f)
            assertTrue(links[i].x < -.17f && rechts[i].x > .17f)
        }
    }

    @Test fun ziegelwerkLaesstRauchAufsteigenUndFlammenAmOfenbodenFlackern() {
        val glb = GlbLeser(File(sammlung, "glb/${SpielbrettModellAsset.ZIEGELBRENNER.datei}"))
        val knoten = glb.json.getValue("nodes").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
        val animation = glb.json.getValue("animations").jsonArray.single().jsonObject
        val sampler = animation.getValue("samplers").jsonArray
        val spuren = animation.getValue("channels").jsonArray.associate {
            val kanal = it.jsonObject
            val ziel = kanal.getValue("target").jsonObject
            val name = knoten[ziel.getValue("node").jsonPrimitive.int]
            val ausgabe = sampler[kanal.getValue("sampler").jsonPrimitive.int].jsonObject.getValue("output")
            (name to ziel.getValue("path").jsonPrimitive.content) to ausgabe.jsonPrimitive.int
        }
        val rauch = knoten.filter { it.startsWith("Rauch_") }
        val flammen = knoten.filter { it.startsWith("Flamme_") }
        assertTrue(rauch.isNotEmpty() && flammen.isNotEmpty())
        for (name in rauch + flammen) {
            val kanal = if (name in rauch) "translation" else "scale"
            val werte = glb.vektoren(spuren.getValue(name to kanal))
            assertEquals(name, werte.first().y, werte.last().y, .0001f)
            if (name in rauch) {
                val start = werte.minBy { it.y }
                assertEquals(.30f, start.x, .001f)
                assertEquals(.92f, start.y, .001f)
                assertEquals(-.065f, start.z, .001f)
                assertTrue(werte.maxOf { it.y } > start.y + .4f)
            } else {
                assertFalse((name to "translation") in spuren)
                assertTrue(werte.maxOf { it.y } - werte.minOf { it.y } > .3f)
            }
        }
    }

    @Test fun derMeteoritBleibtNachDemEinschlagInDerKratermitteLiegen() {
        val ordner=File("src/main/assets/ereignisse")
        val krater=GlbLeser(File(ordner,"krater.glb"))
        for (teil in listOf("Kraterwall","Bauschutt")) {
            val spur=krater.spuren.getValue(teil to "scale")
            val groessen=krater.vektoren(spur.getValue("output").jsonPrimitive.int)
            assertTrue(groessen.take(39).all { it.x<.001f })
            assertTrue(groessen.takeLast(60).all { it.x==1f && it.y==1f && it.z==1f })
        }
        val orte=ordner.listFiles().orEmpty().filter { it.name.startsWith("asteroideneinschlag_") }
        assertEquals(20,orte.size)
        val auflagen=orte.map { datei ->
            val weg=GlbLeser(datei).bewegungen("Meteorit").getValue("Meteorit")
            assertTrue(datei.name,weg.first().y>2f && weg.first().x < -1f)
            val ende=weg.last()
            assertTrue(datei.name,ende.y in 0.25f..0.8f && hypot(ende.x,ende.z)<.1f)
            assertTrue(datei.name,weg.takeLast(15).all { it==ende })
            ende.y
        }
        assertTrue(auflagen.max()-auflagen.min()>.1f)
    }

    private fun forstunfaelle() = File("src/main/assets/ereignisse").listFiles().orEmpty()
        .filter { it.name.startsWith("forstunfall") && it.extension == "glb" }
        .also { assertEquals(8, it.size) }

    @Test fun fichteLiegtWaagerechtUndJedeAstlageWirdErstAmBodenHalbSoDick() {
        for (datei in forstunfaelle()) {
            val glb = GlbLeser(datei)
            val baum = glb.json.getValue("nodes").jsonArray.single {
                it.jsonObject["name"]?.jsonPrimitive?.content == "Fichte"
            }.jsonObject
            val stumpf = baum.getValue("translation").jsonArray[1].jsonPrimitive.float
            val mesh = glb.meshes[baum.getValue("mesh").jsonPrimitive.int]
            val teile = mesh.getValue("primitives").jsonArray.map { it.jsonObject }.associateBy {
                val material = glb.json.getValue("materials").jsonArray[it.getValue("material").jsonPrimitive.int]
                material.jsonObject.getValue("name").jsonPrimitive.content.substringBefore('.')
            }
            fun JsonObject.positionen() = glb.vektoren(getValue("POSITION").jsonPrimitive.int)
            val krone = teile.getValue("Wald")
            val punkte = krone.getValue("attributes").jsonObject.positionen()
            val hoehe = stumpf + punkte.maxOf { it.y }
            assertEquals(datei.name, hoehe / 3f, stumpf + punkte.minOf { it.y }, .001f)
            val astlagen = punkte.filter { hypot(it.x,it.z) > .15f }.map { Math.round(it.y*1000) }.distinct()
            assertEquals(datei.name, 4, astlagen.size)
            val spur = glb.spuren.getValue("Fichte" to "rotation")
            val winkel = glb.vektoren(spur.getValue("output").jsonPrimitive.int).map { 2 * kotlin.math.asin(it.x) }
            assertEquals(datei.name, (Math.PI/2).toFloat(), winkel.last(), .0001f)
            val holz = teile.getValue("Holz")
            assertEquals(datei.name, stumpf, holz.getValue("attributes").jsonObject.positionen().maxOf { it.z }, .0001f)
            for (ziel in holz.getValue("targets").jsonArray) {
                assertTrue(datei.name, ziel.jsonObject.positionen().all { it.x == 0f && it.y == 0f && it.z == 0f })
            }
            val gewichte = glb.spuren.getValue("Fichte" to "weights")
            assertEquals(spur.getValue("input"), gewichte.getValue("input"))
            val werte = glb.skalare(gewichte.getValue("output").jsonPrimitive.int).chunked(4)
            val ziele = krone.getValue("targets").jsonArray.map { it.jsonObject.positionen() }
            for ((lage, y) in astlagen.sorted().withIndex()) {
                val ring = punkte.indices.filter { Math.round(punkte[it].y*1000) == y }
                val tiefe = ring.maxOf { punkte[it].z }
                val dicke = tiefe - ring.minOf { punkte[it].z }
                val ende = ring.map { punkte[it].z + ziele[lage][it].z }
                assertEquals(datei.name, dicke/2, ende.max() - ende.min(), .0001f)
                assertEquals(datei.name, stumpf, ende.max(), .0001f)
                for ((f,a) in winkel.withIndex()) {
                    val frei = stumpf + punkte[ring.first()].y*cos(a) - tiefe*sin(a)
                    val stauchung = werte[f][lage]
                    if (frei > 0) assertEquals(datei.name, 0f, stauchung, .0001f)
                    val abstand = frei + stauchung*(tiefe-stumpf)*sin(a)
                    assertEquals("${datei.name} Bild $f", maxOf(frei,0f), abstand, .0001f)
                }
            }
        }
    }

    private fun unfall(suffix: String = "") = GlbLeser(File("src/main/assets/ereignisse/forstunfall$suffix.glb"))

    @Test fun fichteFedertBeimAufsetzenEinmalKurzNach() {
        for (datei in forstunfaelle()) {
            val glb = GlbLeser(datei)
            val spur = glb.spuren.getValue("Fichte" to "rotation")
            val winkel = glb.vektoren(spur.getValue("output").jsonPrimitive.int).map { 2 * kotlin.math.asin(it.x) }
            val kontakt = winkel.indexOfFirst { abs(it - Math.PI/2) < .0001 }
            assertEquals(datei.name, if ("windmuehle" in datei.name) 87 else 79, kontakt)
            val rueckstoss = winkel.drop(kontakt).map { winkel[kontakt] - it }
            assertTrue(datei.name, rueckstoss.max() in 0.015f..0.035f)
            val gipfel = rueckstoss.indexOf(rueckstoss.max())
            assertTrue(datei.name, rueckstoss.take(gipfel+1).zipWithNext().all { (a,b) -> b >= a })
            assertTrue(datei.name, rueckstoss.drop(gipfel).zipWithNext().all { (a,b) -> b <= a })
            assertTrue(datei.name, rueckstoss.drop(12).all { abs(it) < .0001f })
        }
    }

    @Test fun staubFolgtBeidseitsDerKroneDerStauchungJederAstlage() {
        for (datei in forstunfaelle()) {
            val glb = GlbLeser(datei)
            val gewichte = glb.spuren.getValue("Fichte" to "weights")
            val stauchung = glb.skalare(gewichte.getValue("output").jsonPrimitive.int).chunked(4)
            val wurzel = glb.knoten.getValue("Fichte").getValue("translation").jsonArray
            assertFalse(glb.knoten.keys.any { it.startsWith("Bodenstaub") })
            for (seite in listOf("L","R")) {
                val richtung = if (seite == "L") -1 else 1
                var vorher = wurzel[2].jsonPrimitive.float
                for (i in 0..3) {
                    val name = "Aststaub_${i+1}_$seite"
                    fun spur(pfad: String) = glb.vektoren(glb.spuren.getValue(name to pfad).getValue("output").jsonPrimitive.int)
                    val groesse = spur("scale")
                    val ort = spur("translation")
                    val start = stauchung.indexOfFirst { it[i] > 0f }
                    assertEquals(name, start+1, groesse.indexOfFirst { it.x > .001f })
                    assertTrue(name, groesse.maxOf { it.z } > .25f)
                    assertTrue(name, groesse.drop(start+32).all { it.x < .001f && it.z < .001f })
                    assertTrue(name, ort[start].z > vorher && ort[start].y > wurzel[1].jsonPrimitive.float)
                    assertTrue(name, richtung*(ort[start].x-wurzel[0].jsonPrimitive.float) > 0f)
                    assertTrue(name, richtung*(ort.last().x-ort[start].x) > .1f)
                    vorher = ort[start].z
                }
            }
        }
    }

    @Test fun forsthausZerbrichtAusDemOriginalmodellBeiFesterSchwelle() {
        val original = GlbLeser(File(sammlung, "glb/${SpielbrettModellAsset.FOERSTER.datei}"))
        val szene = unfall()
        // Die zusätzliche Fichte mit Stumpf gehört nur zur Unfallszene.
        val haus = setOf("Schwelle", "Eckstamm", "Brett", "Wand", "Rahmen", "Dach", "Ziegel")
        fun GlbLeser.punkte(namen: Set<String>): Set<List<Int>> = knoten.filterKeys {
            it.substringBefore('.') in namen
        }.values.flatMap { node ->
            val ort = node["translation"]?.jsonArray?.map { it.jsonPrimitive.float } ?: listOf(0f,0f,0f)
            val mesh = meshes[node.getValue("mesh").jsonPrimitive.int]
            mesh.getValue("primitives").jsonArray.flatMap { teil ->
                assertFalse("Starres Bruchstück erwartet", "targets" in teil.jsonObject)
                vektoren(teil.jsonObject.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
            }.map { p -> listOf(p.x,p.y,p.z).mapIndexed { i, v -> Math.round((v+ort[i])*10000f) } }
        }.toSet()
        val vorher = original.punkte(setOf("FOERSTER"))
        val nachher = szene.punkte(haus + setOf("FOERSTER","Stammholz"))
        assertTrue("Fehlende Originalpunkte: ${vorher-nachher}", nachher.containsAll(vorher))
        assertTrue("Schwelle" in szene.knoten)
        assertFalse(szene.spuren.keys.any { it.first == "Schwelle" })
        assertEquals(4, szene.bewegungen("Eckstamm").size)
        assertEquals(24, szene.bewegungen("Ziegel").size)
        assertEquals(10, szene.bewegungen("Dach").size)
        for (teil in haus - "Schwelle") {
            val wege = szene.bewegungen(teil)
            assertTrue(teil, wege.isNotEmpty())
            for ((name, weg) in wege) {
                assertTrue(name, weg.take(55).all { it == weg.first() })
                assertTrue(name, name to "rotation" in szene.spuren)
                assertTrue(name, weg.all { it.y >= 0f })
            }
            if (teil == "Ziegel" || teil == "Dach") {
                assertTrue(teil, wege.values.map { it.first().y-it.last().y }.average() > .2)
            }
        }
    }

    @Test fun forsthausUndBaeckereiHabenDenGleichenFallablauf() {
        val winkel = listOf(unfall(), unfall("_baecker"), unfall("_schreiner")).map { szene ->
            assertEquals(szene.knoten.getValue("Stumpf")["translation"], szene.knoten.getValue("Fichte")["translation"])
            assertTrue("Axthieb" to "rotation" in szene.spuren)
            // Drehung um X, in glTF als Quaternion gespeichert.
            val spur = szene.spuren.getValue("Fichte" to "rotation")
            val zeit = szene.json.getValue("accessors").jsonArray[spur.getValue("input").jsonPrimitive.int].jsonObject
            assertEquals(5f, zeit.getValue("max").jsonArray.single().jsonPrimitive.float, .0001f)
            val werte = szene.vektoren(spur.getValue("output").jsonPrimitive.int)
            assertEquals(151, werte.size)
            werte.map { 2 * kotlin.math.asin(it.x) }
        }
        for (kurve in winkel) {
            assertTrue(kurve.take(24).all { abs(it) < .0001f })
            assertTrue(kurve[55] in 0.75f..0.81f)
            assertEquals(kurve.last(), kurve[79], .0001f)
            assertTrue(kurve[78] < kurve[79])
            for (i in kurve.indices) assertEquals("Bild $i", winkel.first()[i], kurve[i], .02f)
        }
    }

    @Test fun baeckereivordachBrichtBeimZweitenKontaktInZweiTeile() {
        val szene = unfall("_baecker")
        val dach = szene.bewegungen("Vordach").values.toList()
        assertEquals(2, dach.size)
        assertEquals(2, szene.bewegungen("Stütze").size)
        val kontakt = dach.first().indexOfFirst { it != dach.first().first() }
        assertTrue(kontakt in 56..78)
        assertTrue(szene.bewegungen("Dach").values.any { it[kontakt-1].y < it.first().y-.01f })
        for (weg in dach + szene.bewegungen("Stütze").values) {
            assertEquals(kontakt, weg.indexOfFirst { it != weg.first() })
            assertTrue(weg.last().y < weg.first().y-.10f)
        }
        assertTrue(abs(dach[0].last().x-dach[1].last().x) > .5f)
    }

    private fun GlbLeser.farbe(name: String) = json.getValue("materials").jsonArray.map { it.jsonObject }
        .single { it.getValue("name").jsonPrimitive.content == name }
        .getValue("pbrMetallicRoughness").jsonObject.getValue("baseColorFactor")

    @Test fun minenVerwendenZiegelBretterUndDiePassendeLadung() {
        fun modell(name: String) = GlbLeser(File(sammlung, "glb/$name.glb"))
        val bretter = modell("rohstoff_bretter")
        val ziegel = modell("rohstoff_ziegel")
        val stamm = modell("rohstoff_stamm")
        for ((typ, vorkommen, ladung) in listOf(
            Triple("lehmine", "lehm", "Lehm"),
            Triple("kohlemine", "kohle", "Dunkel"),
            Triple("eisenmine", "eisenerz", "Eisenerz"),
            Triple("goldmine", "gold", "Gold"),
        )) {
            val mine = modell(typ)
            for (name in listOf("Holz", "Holzschnitt", "Sand")) {
                assertEquals(typ, bretter.farbe(name), mine.farbe(name))
            }
            assertEquals(typ, stamm.farbe("Holz"), mine.farbe("Holz"))
            assertEquals(typ, ziegel.farbe("Dach"), mine.farbe("Dach"))
            assertEquals(typ, modell("vorkommen_$vorkommen").farbe(ladung), mine.farbe(ladung))
            fun punkte(name: String): List<GelaendeMeshVektor> {
                val material = mine.json.getValue("materials").jsonArray.indexOfFirst {
                    it.jsonObject.getValue("name").jsonPrimitive.content == name
                }
                val teil = mine.meshes.single().getValue("primitives").jsonArray.map { it.jsonObject }
                    .single { it.getValue("material").jsonPrimitive.int == material }
                return mine.vektoren(teil.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
            }
            // In glTF zeigt +Z zum Vorplatz, Y nach oben. Der Knick muss hinter
            // dem letzten Ziegel liegen, auch wenn der Bogen verschoben wird.
            val hinterkante = punkte("Dach").minOf { it.z }
            val vordach = (punkte("Sand") + punkte("Holzschnitt")).filter { it.y > .90f && it.x < .15f }
            assertTrue(typ, vordach.minOf { it.z } >= hinterkante - .03f)
            val gipfel = punkte("Fels").maxBy { it.y }
            assertTrue(typ, gipfel.z < hinterkante && gipfel.y > vordach.maxOf { it.y } + .4f)
            val gleis = punkte("Metall").filter { it.x < 0f }
            val raeder = punkte("Baustahl")
            val spurmitte = (gleis.minOf { it.x } + gleis.maxOf { it.x }) / 2
            val schwellen = punkte("Eichenholz")
            // Beide Rahmen im Stollen müssen das Gleis freilassen.
            val rundholz = punkte("Holz").filter { it.z < hinterkante }
            val gleisrand = gleis.maxOf { abs(it.x - spurmitte) }
            assertTrue(typ, rundholz.all { abs(it.x - spurmitte) > gleisrand })
            for (rahmen in rundholz.partition { it.z > .04f }.toList()) {
                val (links, rechts) = rahmen.partition { it.x < spurmitte }
                for (seite in listOf(links, rechts)) {
                    assertTrue(typ, seite.isNotEmpty())
                    val fuss = seite.minOf { it.y }
                    // Wie beim Rohstoff teilen sich sechs Mantelflächen die
                    // sechs Eckpunkte des Fußrings für die glatte Schattierung.
                    assertEquals(typ, 6, seite.count { abs(it.y - fuss) < .0001f })
                    assertTrue(typ, seite.any { it.y > fuss + .35f })
                }
                // Ein durchgehender Querträger hat gegenüberliegende Enden.
                val oben = links.maxBy { it.y }
                assertTrue(typ, rechts.any {
                    it.x - oben.x > .32f && abs(it.y - oben.y) < .0001f && abs(it.z - oben.z) < .0001f
                })
            }
            for (schiene in gleis.partition { it.x < spurmitte }.toList()) {
                val oben = schiene.filter { it.z > .44f }.maxOf { it.y }
                val schienenkopf = schiene.filter { abs(it.y - oben) < .0001f }
                assertTrue(typ, schienenkopf.minOf { it.z } < hinterkante)
                assertTrue(typ, schiene.filter { it.z >= hinterkante }.all { it.y >= oben - .035f })
                val knick = schienenkopf.minOf { it.z }
                val ende = schiene.filter { it.z < -.08f }.maxBy { it.y }
                val abstieg = oben - ende.y
                assertTrue(typ, abstieg > .43f && abstieg > knick - ende.z)
                // Senkrechter Abstand zur schrägen Schienenoberkante in glTF.
                val lauf = knick - ende.z
                val laenge = hypot(lauf, abstieg)
                fun abstand(p: GelaendeMeshVektor) =
                    ((p.y - oben)*lauf - (p.z - knick)*abstieg) / laenge

                val breite = schiene.minOf { it.x }..schiene.maxOf { it.x }
                val raederAufSchiene = raeder.filter { it.x in breite }
                assertTrue(typ, raederAufSchiene.all { it.z < knick - .12f && abstand(it) >= -.0001f })
                val kontakte = raederAufSchiene.filter { abs(abstand(it)) < .0001f }
                assertTrue(typ, kontakte.isNotEmpty())
                assertTrue(typ, kontakte.maxOf { it.z } - kontakte.minOf { it.z } > .05f)

                // Kohle, Rand und Räder sind dunkel. Nur die Fracht ragt über den Rand.
                val fuhre = punkte(ladung).filter { abstand(it) > .115f }
                assertTrue(typ, fuhre.isNotEmpty())
                assertTrue(typ, fuhre.all { it.z < knick && abs(it.x - spurmitte) < .112f })

                // Jede Brettoberseite hat zwei getrennte Kanten entlang des Gleises.
                val (eben, schraeg) = schwellen.partition { it.z > knick }
                assertEquals(typ, 8, eben.filter { abs(it.y - oben + .03f) < .0001f }.map { it.z }.distinct().size)
                assertEquals(typ, 8, schraeg.filter { abs(abstand(it) + .03f) < .0001f }.map { it.z }.distinct().size)
            }
        }
    }

    @Test fun bohlenBrechenZwischenDenVierEckstaemmen() {
        val bretter = unfall().bewegungen("Brett").values
        // Zwei Stücke je Lage, vorne in der Fensterlage vier. Die Giebelseiten
        // haben zusätzlich je zwei durchgehende und zwei kurze Bohlen.
        assertEquals(22, bretter.size)
        for (z in listOf(-.161f, .269f)) {
            val lagen = bretter.filter { abs(it.first().z-z)<.001f }.groupBy { Math.round(it.first().y*100) }
            assertEquals(3, lagen.size)
            for ((hoehe, lage) in lagen) {
                val mitFenstern = z > 0 && hoehe == 21
                assertEquals(if (mitFenstern) 4 else 2, lage.size)
                val sortiert = lage.sortedBy { it.first().x }
                val links = sortiert.first()
                val rechts = sortiert.last()
                assertTrue(links.first().x < -.25f && rechts.first().x > -.25f)
                assertTrue(links.indices.any { i ->
                    abs((links[i].x-links.first().x)-(rechts[i].x-rechts.first().x)) > .01f ||
                        abs(links[i].y-rechts[i].y) > .01f || abs(links[i].z-rechts[i].z) > .01f
                })
            }
        }
    }

    @Test fun forsthausVerwendetDieFarbenDerBretterUndDachziegel() {
        val bretter = GlbLeser(File(sammlung, "glb/rohstoff_bretter.glb"))
        val ziegel = GlbLeser(File(sammlung, "glb/rohstoff_ziegel.glb"))
        val brett = GlbLeser(File(sammlung, "glb/foerster.glb"))
        val unfall = GlbLeser(File("src/main/assets/ereignisse/forstunfall.glb"))
        for (haus in listOf(brett, unfall)) {
            for (name in listOf("Holz", "Holzschnitt", "Sand")) {
                assertEquals(bretter.farbe(name), haus.farbe(name))
            }
            assertEquals(ziegel.farbe("Dach"), haus.farbe("Dach"))
        }
    }

    private fun GlbLeser.bauteile(): Map<String, Set<GelaendeMeshVektor>> {
        val materialien = json.getValue("materials").jsonArray
        return meshes.single().getValue("primitives").jsonArray.associate { teil ->
            val index = teil.jsonObject.getValue("material").jsonPrimitive.int
            val position = teil.jsonObject.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int
            materialien[index].jsonObject.getValue("name").jsonPrimitive.content to vektoren(position).toSet()
        }
    }

    @Test fun jederMarktstandZeigtMitSchildUndAuslageNachAussen() {
        for ((name, anzahl) in listOf("marktplatz" to 3, "grossmarktplatz" to 6)) {
            val teile = GlbLeser(File(sammlung, "glb/$name.glb")).bauteile()
            val schilder = teile.getValue("Kabine")
            val waren = listOf("Apfel", "Zinnober", "Brot").flatMap { teile.getValue(it) }
            repeat(anzahl) { i ->
                // In glTF zeigt die erste Verkaufsseite nach +Z. Jeden Stand in diese Lage zurückdrehen.
                val winkel = i * 2 * Math.PI / anzahl
                val s = sin(winkel)
                val c = cos(winkel)
                fun vorne(p: GelaendeMeshVektor) = p.x * s + p.z * c
                fun seitlich(p: GelaendeMeshVektor) = p.x * c - p.z * s
                val stand = "$name Stand ${i + 1}"
                val schild = schilder.filter { vorne(it) > .4 }
                assertEquals(stand, schilder.size / anzahl, schild.size)
                assertEquals(stand, 0.0, schild.map(::seitlich).average(), .001)
                assertTrue(stand, waren.any { vorne(it) > .42 && abs(seitlich(it)) < .2 })
            }
        }
    }

    @Test fun maerkteBehaltenHolzbauUndZiegeldachBeiVersorgungsausfall() {
        val forsthaus = GlbLeser(File(sammlung, "glb/foerster.glb"))
        val auslage = setOf("Apfel", "Zinnober", "Brot")
        val holzUndZiegel = listOf("Holz", "Holzschnitt", "Eichenholz", "Dach", "Ziegelrot", "Tonrot")
        for (name in listOf("marktplatz", "grossmarktplatz")) {
            val markt = GlbLeser(File(sammlung, "glb/$name.glb"))
            val voll = markt.bauteile()
            val leer = GlbLeser(File(sammlung, "glb/${name}_unversorgt.glb")).bauteile()
            assertTrue(name, markt.dreiecke().size in 1..600)
            for (material in holzUndZiegel) {
                assertEquals(name, forsthaus.farbe(material), markt.farbe(material))
            }
            for (material in holzUndZiegel + listOf("Kabine", "Signal", "Kalk")) {
                assertEquals("$name $material", voll.getValue(material), leer.getValue(material))
            }
            assertTrue(name, voll.keys.containsAll(auslage))
            assertTrue(name, leer.keys.none { it in auslage })
        }
    }

    @Test fun truppenFaerbenNurDieVorgesehenenFlaechenIhrerModelle() {
        val erwartet = mapOf(
            SpielbrettModellAsset.RITTER to setOf("Indigo", "Zinnober", "Eisen"),
            SpielbrettModellAsset.PYROMANE to setOf("Spielerfarbe"),
            SpielbrettModellAsset.PANZER to setOf("Militaer"),
            SpielbrettModellAsset.KRIEGSSCHIFF to setOf("Militaer"),
            SpielbrettModellAsset.KUTSCHE to emptySet(),
        )
        for ((asset, farbig) in erwartet) {
            val glb = GlbLeser(File(sammlung, "glb/${asset.datei}"))
            val materialien = glb.json.getValue("materials").jsonArray
            val namen = glb.meshes.flatMap { it.getValue("primitives").jsonArray }.map {
                val index = it.jsonObject.getValue("material").jsonPrimitive.int
                materialien[index].jsonObject.getValue("name").jsonPrimitive.content
            }
            assertEquals(asset.name, farbig, namen.filter(asset::nutztSpielerfarbe).toSet())
            assertTrue(asset.name, namen.any { !asset.nutztSpielerfarbe(it) })
        }
    }

    @Test fun pyromaneHatEinSpielermaterialUndEineUnabhaengigeFlamme() {
        val glb=GlbLeser(File(sammlung,"glb/${SpielbrettModellAsset.PYROMANE.datei}"))
        val materialien=glb.json.getValue("materials").jsonArray
        val namen=glb.meshes.single().getValue("primitives").jsonArray.map {
            val index=it.jsonObject.getValue("material").jsonPrimitive.int
            materialien[index].jsonObject.getValue("name").jsonPrimitive.content
        }
        assertTrue(namen.containsAll(listOf("Spielerfarbe","Gold","Zinnober")))
    }

    @Test
    fun katalogDecktAlleExportiertenKartentypenMitPassendenMassenAb() {
        val manifest = Json.parseToJsonElement(File(sammlung, "manifest.json").readText()).jsonObject
        val spielManifest = Json.parseToJsonElement(File(sammlung, "spiel_gelaende_manifest.json").readText()).jsonObject
        val offshoreManifest = Json.parseToJsonElement(File(sammlung, "offshore_manifest.json").readText()).jsonObject
        val lagerManifest = Json.parseToJsonElement(File(sammlung, "lager_manifest.json").readText()).jsonObject
        val katalogManifest = Json.parseToJsonElement(File(sammlung, "katalog_manifest.json").readText()).jsonObject
        val empfang = Json.parseToJsonElement(File(sammlung, "empfangsgebaeude_manifest.json").readText()).jsonObject
        val hallen = Json.parseToJsonElement(File(sammlung, "bahnhofshallen_manifest.json").readText()).jsonObject
        val haefen = Json.parseToJsonElement(File(sammlung, "hafenanlagen_manifest.json").readText()).jsonObject
        val zug = Json.parseToJsonElement(File(sammlung, "dampfzug_manifest.json").readText()).jsonObject
        val kapitel = Json.parseToJsonElement(File(sammlung, "kapitel_manifest.json").readText()).jsonObject
        val kartenAssets = kapitel.getValue("assets").jsonArray + zug.getValue("assets").jsonArray + haefen.getValue("assets").jsonArray +
            empfang.getValue("assets").jsonArray + hallen.getValue("assets").jsonArray +
            manifest.getValue("assets").jsonArray + spielManifest.getValue("assets").jsonArray +
            offshoreManifest.getValue("assets").jsonArray + lagerManifest.getValue("assets").jsonArray +
            katalogManifest.getValue("assets").jsonArray
        assertEquals(kartenAssets.size, SpielbrettModellAsset.entries.size)
        assertEquals(kartenAssets.map { it.jsonObject.getValue("id").jsonPrimitive.content }.toSet(),
            SpielbrettModellAsset.entries.map { it.name }.toSet())
        kartenAssets.forEach { eintrag ->
            val obj = eintrag.jsonObject
            val asset = SpielbrettModellAsset.valueOf(obj.getValue("id").jsonPrimitive.content)
            assertTrue(asset.assetPfad, File(sammlung, "glb/${asset.datei}").isFile)
            val masse = obj.getValue("dimensions_blender").jsonArray.map { it.jsonPrimitive.float }
            listOf(asset.breite, asset.tiefe, asset.hoehe).zip(masse).forEach { (ist, soll) ->
                assertEquals(asset.name, soll, ist, 0.00001f)
            }
        }
        BauteilTyp.entries.forEach {
            assertEquals(if (it == BauteilTyp.ACKERBAU) "FELD" else it.name, SpielbrettModellAsset.fuerBauteil(it).name)
        }
        Rohstoff.entries.forEach {
            val name = if (it == Rohstoff.GETREIDE) "WEIZEN" else it.name
            assertEquals("ROHSTOFF_$name", SpielbrettModellAsset.fuerRohstoff(it).name)
        }
        GelaendeTyp.entries.forEach { assertEquals("GELAENDE_${it.name}", SpielbrettModellAsset.fuerGelaende(it).name) }
        VorkommensArt.entries.forEach { assertEquals("VORKOMMEN_${it.name}", SpielbrettModellAsset.fuerVorkommen(it).name) }
        SpielObjektForm.entries.forEach { assertNotNull(SpielbrettModellAsset.fuerForm(it)) }
    }

    @Test
    fun empfangsgebaeudeBehaltenDenBaukoerperOhneDasFesteKataloggleis() {
        for (typ in listOf(BauteilTyp.BAHNHOF, BauteilTyp.GROSSBAHNHOF, BauteilTyp.HAUPTBAHNHOF)) {
            val katalog = SpielbrettModellAsset.fuerBauteil(typ)
            val spiel = katalog.ohneFestesGleis()
            assertNotEquals(katalog, spiel)
            fun punkte(asset: SpielbrettModellAsset): Set<List<Int>> {
                val glb = GlbLeser(File(sammlung, "glb/${asset.datei}"))
                return glb.meshes.flatMap { mesh ->
                    mesh.getValue("primitives").jsonArray.flatMap { primitive ->
                        val position = primitive.jsonObject.getValue("attributes").jsonObject.getValue("POSITION")
                        glb.vektoren(position.jsonPrimitive.int)
                    }
                }.filter { asset == spiel || it.z < 0.38f }
                    .map { p -> listOf(p.x, p.y, p.z).map { Math.round(it * 10000f) } }.toSet()
            }
            // Im Katalog beginnt die erste Schwelle bei +0,39 m, der Sockel endet bei +0,345 m.
            assertEquals(typ.name, punkte(katalog), punkte(spiel))
        }
    }

    @Test
    fun exportierteDreieckseckenPassenInBeidenOrientierungenExaktInsRaster() {
        // Die echten GLB-Positionsdaten prüfen, nicht nur angenommene Bounding-Box-Maße.
        val bytes = File(sammlung, "glb/gelaende_ebene.glb").readBytes()
        val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val jsonLaenge = buffer.getInt(12)
        val gltf = Json.parseToJsonElement(bytes.copyOfRange(20, 20 + jsonLaenge).decodeToString()).jsonObject
        val positionAccessor = gltf.getValue("accessors").jsonArray[0].jsonObject
        val view = gltf.getValue("bufferViews").jsonArray[positionAccessor.getValue("bufferView").jsonPrimitive.int].jsonObject
        val offset = 28 + jsonLaenge + (view["byteOffset"]?.jsonPrimitive?.int ?: 0) +
            (positionAccessor["byteOffset"]?.jsonPrimitive?.int ?: 0)
        val vertices = (0 until positionAccessor.getValue("count").jsonPrimitive.int).map { index ->
            BrettPunkt(buffer.getFloat(offset + index * 12), buffer.getFloat(offset + index * 12 + 8))
        }.distinct()
        for (ausrichtung in DreieckAusrichtung.entries) {
            val dreieck = grundDreieck(DreieckPosition(0, 0, ausrichtung), BrettPunkt(0f, 0f))
            val winkel = Math.toRadians(gelaendeModellDrehung(ausrichtung).toDouble())
            val transformiert = vertices.map { punkt ->
                BrettPunkt(
                    dreieck.mittelpunkt.x + (punkt.x * cos(winkel) + punkt.z * sin(winkel)).toFloat() * gelaendeModellSkalierung,
                    dreieck.mittelpunkt.z + (-punkt.x * sin(winkel) + punkt.z * cos(winkel)).toFloat() * gelaendeModellSkalierung,
                )
            }
            dreieck.ecken.forEach { ecke -> assertTrue("$ausrichtung: $ecke", transformiert.any {
                abs(it.x - ecke.x) < 0.00001f && abs(it.z - ecke.z) < 0.00001f
            }) }
        }
    }

    @Test
    fun sockelSchliesstDieLandseitenBisZurGlbUnterkante() {
        val geometrie = berechneSpielbrettGeometrie(KartenHexagon(radius = 2))
        val typ = DreieckTyp("Ebene", androidx.compose.ui.graphics.Color.Green)
        val unterkante = OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE - MODELL_BODEN_DICKE * gelaendeModellSkalierung
        val mesh = erstelleAbgeschraegteGelaendeMeshes(geometrie,
            listOf(DreieckAuflage(geometrie.dreiecke.first().position, typ)),
            oberkante = unterkante + 0.001f, bevelHoehe = 0f).getValue(typ)
        assertEquals(OBERFLAECHEN_ABSTAND, mesh.ecken.minOf { it.position.y }, 0.00001f)
        assertEquals(unterkante + 0.001f, mesh.ecken.maxOf { it.position.y }, 0.00001f)
        assertTrue(mesh.ecken.all { it.position.y < OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE })
        assertTrue(mesh.ecken.all { it.normale.x.isFinite() && it.normale.y.isFinite() && it.normale.z.isFinite() })
    }

    @Test
    fun spielGlbsUndErsatzgeometrieHabenExaktDasselbeWasserfugenProfil() {
        val geometrie = berechneSpielbrettGeometrie(KartenHexagon(radius = 2))
        for (gelaende in GelaendeTyp.entries) {
            val original = SpielbrettModellAsset.fuerGelaende(gelaende)
            val spiel = original.fuerDarstellung(true)
            assertNotEquals(original, spiel)
            assertEquals(original, original.fuerDarstellung(false))
            val glb = GlbLeser(File(sammlung, "glb/${spiel.datei}"))
            val boden = glb.meshes.single { it.getValue("name").jsonPrimitive.content == "Wasserfugen_Boden" }
            val primitive = boden.getValue("primitives").jsonArray.single().jsonObject
            val attribute = primitive.getValue("attributes").jsonObject
            val positionen = glb.vektoren(attribute.getValue("POSITION").jsonPrimitive.int)
            val normalen = glb.vektoren(attribute.getValue("NORMAL").jsonPrimitive.int)
            val oberflaeche = positionen.filterIndexed { index, _ -> normalen[index].y > 0f }
            for (ausrichtung in DreieckAusrichtung.entries) {
                val dreieck = geometrie.dreiecke.first { it.position.ausrichtung == ausrichtung }
                val winkel = Math.toRadians(gelaendeModellDrehung(ausrichtung).toDouble())
                val transformiert = oberflaeche.map { p -> GelaendeMeshVektor(
                    dreieck.mittelpunkt.x + (p.x * cos(winkel) + p.z * sin(winkel)).toFloat() * gelaendeModellSkalierung,
                    OBERFLAECHEN_ABSTAND + AUFLAGEN_HOEHE + (p.y - MODELL_BODEN_DICKE) * gelaendeModellSkalierung,
                    dreieck.mittelpunkt.z + (-p.x * sin(winkel) + p.z * cos(winkel)).toFloat() * gelaendeModellSkalierung,
                ) }
                val typ = DreieckTyp("Test", androidx.compose.ui.graphics.Color.Green)
                val ersatz = erstelleAbgeschraegteGelaendeMeshes(geometrie,
                    listOf(DreieckAuflage(dreieck.position, typ))).getValue(typ).ecken.filter { it.normale.y > 0f }.map { it.position }
                fun gleich(a: GelaendeMeshVektor, b: GelaendeMeshVektor) =
                    abs(a.x - b.x) < .00001f && abs(a.y - b.y) < .00001f && abs(a.z - b.z) < .00001f
                assertTrue("$spiel $ausrichtung: GLB passt zur Ersatzoberfläche", transformiert.all { a -> ersatz.any { gleich(a, it) } })
                assertTrue("$spiel $ausrichtung: Ersatzoberfläche passt zum GLB", ersatz.all { a -> transformiert.any { gleich(a, it) } })
            }
        }
    }

    @Test
    fun spielVariantenErhaltenAlleDekorationspunkteUndMaterialfarben() {
        fun schluessel(p: GelaendeMeshVektor) = listOf(p.x, p.y, p.z).map { Math.round(it * 100000f) }
        for (gelaende in GelaendeTyp.entries) {
            val original = SpielbrettModellAsset.fuerGelaende(gelaende)
            val vorher = GlbLeser(File(sammlung, "glb/${original.datei}"))
            val nachher = GlbLeser(File(sammlung, "glb/${original.fuerDarstellung(true).datei}"))
            fun punkte(glb: GlbLeser, spiel: Boolean) = glb.meshes
                .filter { !spiel || it.getValue("name").jsonPrimitive.content != "Wasserfugen_Boden" }
                .flatMap { mesh -> mesh.getValue("primitives").jsonArray.flatMap { primitive ->
                    glb.vektoren(primitive.jsonObject.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
                } }.filter { spiel || abs(kotlin.math.hypot(it.x, it.z) - .86f) > .00001f || it.y > .08001f }
                .map(::schluessel).toSet()
            assertEquals(original.name, punkte(vorher, false), punkte(nachher, true))
            fun farben(glb: GlbLeser) = glb.json.getValue("materials").jsonArray.associate {
                it.jsonObject.getValue("name").jsonPrimitive.content to it.jsonObject.getValue("pbrMetallicRoughness")
            }
            assertEquals(original.name, farben(vorher), farben(nachher))
        }
    }

    @Test
    fun alleAnschlussvariantenHabenStahldachUndZiegelmauerwerk() {
        val variante = Regex("(HALLE|SPEICHER)_[0-9]{2}")
        val hallen = SpielbrettModellAsset.entries.filter { it.name.matches(variante) }
        assertEquals(27, hallen.size)
        for (halle in hallen) {
            val glb = GlbLeser(File(sammlung, "glb/${halle.datei}"))
            val palette = glb.json.getValue("materials").jsonArray
            val materialien = glb.meshes.flatMap { it.getValue("primitives").jsonArray }
                .map { palette[it.jsonObject.getValue("material").jsonPrimitive.int].jsonObject }
                .associateBy { it.getValue("name").jsonPrimitive.content }
            assertTrue(halle.name, materialien.keys.containsAll(listOf("Ziegel", "Klinker", "Moertel", "Spielerfarbe")))
            for (name in listOf("Stahlblech", "Stehfalz")) {
                val pbr = materialien.getValue(name).getValue("pbrMetallicRoughness").jsonObject
                assertTrue("$halle $name", (pbr["metallicFactor"]?.jsonPrimitive?.float ?: 1f) > .5f)
            }
        }
    }

    @Test
    fun jedeGleishalleHatNurAnDenBelegtenKantenFreieTore() {
        val hallen = SpielbrettModellAsset.entries.filter { it.name.removePrefix("HALLE_").toIntOrNull() != null }
        assertEquals(13, hallen.size)
        val speicher = SpielbrettModellAsset.entries.filter { it.name.startsWith("SPEICHER_") }
        assertEquals(14, speicher.size)
        for (halle in hallen + speicher) {
            val maske = halle.name.substringAfter('_').toInt()
            val modell = GlbLeser(File(sammlung, "glb/${halle.datei}"))
            val dreiecke = modell.dreiecke()
            for (seite in 0..5) {
                val winkel = Math.toRadians(seite * 60.0)
                val c = cos(winkel).toFloat()
                val s = sin(winkel).toFloat()
                // Dreiecke quer zur Zufahrt projizieren, nur die vordere Gebäudehälfte prüfen.
                // Selbst beim kleinsten Maßstab 0,9 muss das Gleisbett von +/-0,14 m frei sein.
                fun versperrt(quer: Float, y: Float) = dreiecke.any { dreieck ->
                    if (dreieck.all { it.x * c - it.z * s < 0.20f }) return@any false
                    fun seiteVon(a: GelaendeMeshVektor, b: GelaendeMeshVektor): Float {
                        val ax = a.x * s + a.z * c
                        val bx = b.x * s + b.z * c
                        return (bx - ax) * (y - a.y) - (b.y - a.y) * (quer - ax)
                    }
                    val (a, b, d) = dreieck
                    val u = seiteVon(a, b)
                    val v = seiteVon(b, d)
                    val w = seiteVon(d, a)
                    abs(u + v + w) > 0.0000001f && (minOf(u, v, w) >= 0f || maxOf(u, v, w) <= 0f)
                }
                val wand = maske and (1 shl seite) == 0
                for (y in listOf(0.018f, 0.085f, 0.19f)) {
                    for (quer in listOf(-0.156f, -0.075f, 0f, 0.075f, 0.156f)) {
                        assertEquals("$halle Seite $seite bei $quer/$y", wand, versperrt(quer, y))
                    }
                }
                if (wand) {
                    for (quer in listOf(-.10f, 0f, .10f)) {
                        assertFalse("$halle Seite $seite Oberlicht bei $quer", versperrt(quer, .23f))
                    }
                    assertTrue("$halle Seite $seite ohne Fensterpfosten", versperrt(.053f, .23f))
                }
                assertTrue("$halle ohne Torsturz", versperrt(0f, 0.336f))
            }
        }
    }

    private fun lichtpunkte(asset: SpielbrettModellAsset): List<GelaendeMeshVektor> {
        val modell = GlbLeser(File(sammlung, "glb/${asset.datei}"))
        val materialien = modell.json.getValue("materials").jsonArray
        val glas = modell.meshes.single().getValue("primitives").jsonArray.single {
            val index = it.jsonObject.getValue("material").jsonPrimitive.int
            materialien[index].jsonObject.getValue("name").jsonPrimitive.content == "Licht"
        }.jsonObject
        return modell.vektoren(glas.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
    }

    @Test fun panzerrohrEndetAmStartDerSchussbahn() {
        val glb = GlbLeser(File(sammlung, "glb/panzer.glb"))
        val turm = glb.json.getValue("nodes").jsonArray.map { it.jsonObject }
            .single { it.getValue("name").jsonPrimitive.content == "Panzerturm" }
        val pivot = turm.getValue("translation").jsonArray.map { it.jsonPrimitive.float }
        assertEquals(TURM_X, pivot[0], .0001f)
        assertEquals(TURM_Y, pivot[1], .0001f)
        assertEquals(0f, pivot[2], .0001f)
        val mesh = glb.meshes[turm.getValue("mesh").jsonPrimitive.int]
        val punkte = mesh.getValue("primitives").jsonArray.flatMap {
            glb.vektoren(it.jsonObject.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
        }
        assertEquals(ROHR_LAENGE, punkte.maxOf { it.x }, .0001f)
        val muendung = punkte.filter { abs(it.x - ROHR_LAENGE) < .0001f }
        assertEquals(ROHR_HOEHE, pivot[1] + muendung.map { it.y }.average().toFloat(), .0001f)
        assertEquals(0f, muendung.map { it.z }.average().toFloat(), .0001f)
    }

    @Test fun loklichtBeginntMittigAnDerVorderseiteDerLaterne() {
        val punkte = lichtpunkte(SpielbrettModellAsset.DAMPFLOK)
        assertEquals(punkte.maxOf { it.x }, LOKLICHT_FRONT, .00001f)
        assertEquals((punkte.minOf { it.y } + punkte.maxOf { it.y }) / 2f, LOKLICHT_HOEHE, .00001f)
        assertEquals(0f, (punkte.minOf { it.z } + punkte.maxOf { it.z }) / 2f, .00001f)
    }

    @Test fun untererLichtkegelBleibtBeiJederDrehungUeberBeidenKraenen() {
        val punkte = lichtpunkte(SpielbrettModellAsset.HAFEN_FEUER)
        assertEquals((punkte.minOf { it.y } + punkte.maxOf { it.y }) / 2f, HAFENLICHT_GLASHOEHE, .00001f)

        val dach = SpielbrettModellAsset.entries.filter { it.name.startsWith("SPEICHER_") }.minOf { it.hoehe }
        val quelle = dach + HAFENLICHT_GLASHOEHE - HAFENLICHT_VORSPRUNG * HAFENLICHT_GEFAELLE
        val gefaelle = tan(atan(HAFENLICHT_GEFAELLE) + HAFENLICHT_AUSSENWINKEL)
        val kante = KartenKante.zwischen(KartenEcke(0, 0), KartenEcke(2, 0))
        for (rechts in listOf(false, true)) for (kurz in listOf(false, true)) {
            val kai = Hafenkai(kante, BrettPunkt(1f, 0f), rechts, kran = true, kurz = kurz)
            // Bei voller Drehung bestimmt allein die Entfernung zur Turmachse die tiefste Strahlhöhe.
            val abstand = GlbLeser(File(sammlung, "glb/${kai.modell.datei}")).dreiecke().flatten().minOf { p ->
                val radius = hypot(p.x * kai.laengsfaktor + kai.modellVersatz.x, p.z + kai.modellVersatz.z)
                quelle - (radius - HAFENLICHT_VORSPRUNG) * gefaelle - p.y
            }
            assertTrue("${kai.modell}, kurz=$kurz, Abstand zum Licht $abstand", abstand > .03f)
        }
    }

    @Test fun echteKaikantenLassenDemFrachterPlatzBisUnterBeideAusleger() {
        val schiff = SpielbrettModellAsset.FRACHTSCHIFF
        val rumpf = GlbLeser(File(sammlung, "glb/${schiff.datei}")).dreiecke().flatten()
        val faktor = FRACHTER_LAENGE / schiff.breite
        val halbeBreite = rumpf.maxOf { abs(it.z) } * faktor
        val hoehe = rumpf.maxOf { it.y } * faktor + WASSER_DREIECK_HOEHE - (OBJEKT_BASIS_HOEHE - .012f)
        for (rechts in listOf(false, true)) for (kran in listOf(false, true)) {
            val kai = Hafenkai(KartenKante.zwischen(KartenEcke(0, 0), KartenEcke(2, 0)),
                BrettPunkt(1f, 0f), rechts, kran)
            val dreiecke = GlbLeser(File(sammlung, "glb/${kai.modell.datei}")).dreiecke()
            val punkte = dreiecke.flatten()
            for (steg in listOf(kai, kai.copy(kurz = true))) {
                val kopf = punkte.maxOf { it.x } * steg.laengsfaktor + steg.modellVersatz.x
                assertTrue(steg.liegeabstand - halbeBreite > kopf)
                assertTrue(steg.liegeabstand - rumpf.maxOf { abs(it.x) } * faktor > .5f)
            }
            assertTrue(punkte.minOf { it.y } + OBJEKT_BASIS_HOEHE - .012f < WASSER_DREIECK_HOEHE)
            assertTrue(punkte.maxOf { it.x } < GRUNDDREIECK_SEITENLAENGE / 2f)
            val seite = if (rechts) 1f else -1f
            // Auch Dreiecke mit einer hochliegenden Spitze müssen den Korridor freihalten.
            for (flaeche in dreiecke) {
                assertTrue("${kai.modell} ragt in die Fahrspur", flaeche.all { it.y > hoehe } ||
                    flaeche.all { it.z * seite > halbeBreite })
                assertTrue("${kai.modell} ragt in die Nachbarspur",
                    flaeche.all { it.x * .8660254f - it.z * seite * .5f > halbeBreite })
            }
            val abstand = punkte.filter { it.y < hoehe }.minOf { it.z * seite } - halbeBreite
            assertTrue("Abstand am Fender $abstand", abstand in 0.005f..0.025f)
            assertEquals(kran, punkte.any { abs(it.z) < .02f && it.y > hoehe })
        }
    }

    private class GlbLeser(datei: File) {
        private val bytes = datei.readBytes()
        private val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        private val jsonLaenge = buffer.getInt(12)
        val json = Json.parseToJsonElement(bytes.copyOfRange(20, 20 + jsonLaenge).decodeToString()).jsonObject
        val meshes = json.getValue("meshes").jsonArray.map { it.jsonObject }
        val knoten by lazy {
            json.getValue("nodes").jsonArray.map { it.jsonObject }.associateBy { it.getValue("name").jsonPrimitive.content }
        }
        val spuren by lazy {
            val animation = json.getValue("animations").jsonArray.single().jsonObject
            animation.getValue("channels").jsonArray.associate { kanal ->
                val ziel = kanal.jsonObject.getValue("target").jsonObject
                val node = json.getValue("nodes").jsonArray[ziel.getValue("node").jsonPrimitive.int].jsonObject
                val name = node.getValue("name").jsonPrimitive.content
                val sampler = kanal.jsonObject.getValue("sampler").jsonPrimitive.int
                (name to ziel.getValue("path").jsonPrimitive.content) to animation.getValue("samplers").jsonArray[sampler].jsonObject
            }
        }
        fun bewegungen(art: String) = spuren.filterKeys { (name, pfad) ->
            name.substringBefore('.') == art && pfad == "translation"
        }.mapKeys { it.key.first }.mapValues { vektoren(it.value.getValue("output").jsonPrimitive.int) }

        fun dreiecke(): List<List<GelaendeMeshVektor>> = meshes.flatMap { mesh ->
            mesh.getValue("primitives").jsonArray.flatMap { eintrag ->
                val primitive = eintrag.jsonObject
                val punkte = vektoren(primitive.getValue("attributes").jsonObject.getValue("POSITION").jsonPrimitive.int)
                val index = primitive.getValue("indices").jsonPrimitive.int
                val accessor = json.getValue("accessors").jsonArray[index].jsonObject
                val view = json.getValue("bufferViews").jsonArray[accessor.getValue("bufferView").jsonPrimitive.int].jsonObject
                val start = 28 + jsonLaenge + (view["byteOffset"]?.jsonPrimitive?.int ?: 0) +
                    (accessor["byteOffset"]?.jsonPrimitive?.int ?: 0)
                val typ = accessor.getValue("componentType").jsonPrimitive.int
                List(accessor.getValue("count").jsonPrimitive.int) { i ->
                    punkte[when (typ) {
                        5121 -> buffer.get(start + i).toInt() and 255
                        5123 -> buffer.getShort(start + 2 * i).toInt() and 65535
                        5125 -> buffer.getInt(start + 4 * i)
                        else -> error("Unbekannter Indextyp $typ")
                    }]
                }.chunked(3)
            }
        }

        fun skalare(index: Int) = lese(index, 4) { buffer.getFloat(it) }

        fun vektoren(index: Int) = lese(index, 12) { start ->
            GelaendeMeshVektor(buffer.getFloat(start), buffer.getFloat(start + 4), buffer.getFloat(start + 8))
        }

        private fun <T> lese(index: Int, bytes: Int, wert: (Int) -> T): List<T> {
            val accessor = json.getValue("accessors").jsonArray[index].jsonObject
            val view = json.getValue("bufferViews").jsonArray[accessor.getValue("bufferView").jsonPrimitive.int].jsonObject
            val offset = 28 + jsonLaenge + (view["byteOffset"]?.jsonPrimitive?.int ?: 0) +
                (accessor["byteOffset"]?.jsonPrimitive?.int ?: 0)
            val schritt = view["byteStride"]?.jsonPrimitive?.int ?: if (accessor.getValue("type").jsonPrimitive.content == "VEC4") 16 else bytes
            return List(accessor.getValue("count").jsonPrimitive.int) { wert(offset + it * schritt) }
        }
    }

    @Test
    fun wirtschaftsmodelleUndVorkommenSindInBeidenZuordnungswegenIdentisch() {
        val spieler = SpielerId("modell-test")
        val teich = Spezialfeld(SpezialfeldTyp.TEICH, KartenEcke(6, 4))
        val wirtschaft = BauteilTyp.entries.filter { it.art == BauteilArt.WIRTSCHAFTSREGION }
        wirtschaft.forEach { bauteil ->
            // Für die Darstellung genügt ein gültiges Testfeld; Bauvoraussetzungen prüft die Engine.
            val vorkommen = when (bauteil) {
                BauteilTyp.BOHRTURM -> VorkommensArt.ROHOEL
                BauteilTyp.KOHLEMINE -> VorkommensArt.KOHLE
                BauteilTyp.EISENMINE -> VorkommensArt.EISENERZ
                BauteilTyp.LEHMINE -> VorkommensArt.LEHM
                BauteilTyp.GOLDMINE -> VorkommensArt.GOLD
                else -> null
            }
            val feld = if (bauteil == BauteilTyp.ANGLER) teich.positionen.first() else KartenDreieck(0, 0, DreieckHaelfte.OBEN)
            val terrain = when {
                bauteil == BauteilTyp.FOERSTER -> GelaendeTyp.WALD
                vorkommen != null && vorkommen != VorkommensArt.ROHOEL -> GelaendeTyp.GEBIRGE
                else -> GelaendeTyp.EBENE
            }
            val karte = Spielkarte(
                id = "modelle", name = "Modelle", nahrungskette = true, hexagon = KartenHexagon(radius = 5),
                gelaendefelder = if (bauteil == BauteilTyp.ANGLER) teich.positionen.map { Landfeld(it, GelaendeTyp.EBENE) } else listOf(Landfeld(feld, terrain)),
                spezialfelder = if (bauteil == BauteilTyp.ANGLER) listOf(teich) else emptyList(),
                vorkommen = vorkommen?.let { listOf(RohstoffVorkommen(feld, it)) }.orEmpty(),
                belegung = KartenBelegung(felder = listOf(FeldBelegung(feld,
                    if (bauteil == BauteilTyp.GESCHAEFTSBANK) FeldAnlage.Geschaeftsbank else FeldAnlage.Wirtschaftsregion(bauteil)))),
            )
            val beobachtung = requireNotNull(BeobachtungsAuswertung.fuerSpieler(
                SpielZustand(spieler = listOf(Spieler(spieler, "Test")), karte = karte), spieler,
            ).karte)
            val lokal = karte.zu3DModell()
            val remote = beobachtung.zu3DModell()
            assertEquals(lokal.feldObjekte.map { it.typ.modellAsset }, remote.feldObjekte.map { it.typ.modellAsset })
            assertEquals(SpielbrettModellAsset.fuerBauteil(bauteil), lokal.feldObjekte.last().typ.modellAsset)
            assertEquals(lokal.auflagen.map { it.typ.modellAsset }, remote.auflagen.map { it.typ.modellAsset })
            // Neue Beobachtungen behalten Vorkommen beim Transport; alte Daten ohne das Feld lesbar.
            val json = Json.encodeToString(beobachtung)
            assertEquals(beobachtung, Json.decodeFromString<de.teutonstudio.zentralbank.fachlogik.beobachtung.KartenBeobachtung>(json))
            val alt = Json.parseToJsonElement(json).jsonObject.filterKeys { it != "vorkommen" }
            assertTrue(Json.decodeFromString<de.teutonstudio.zentralbank.fachlogik.beobachtung.KartenBeobachtung>(JsonObject(alt).toString()).vorkommen.isEmpty())
        }
    }
}
