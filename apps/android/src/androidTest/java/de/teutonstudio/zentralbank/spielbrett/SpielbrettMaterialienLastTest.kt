package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.ui.graphics.Color
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class SpielbrettMaterialienLastTest {
    @Test
    fun vieleMetadatenRevisionenTeilenNativeMaterialienBeiGleicherDarstellung() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val loader = MaterialLoader(Engine())
            run {
                val cache = SpielbrettMaterialien(loader)
                val basis = SpielObjektTyp("Verwaltung", Color.Red, SpielObjektForm.HAUPTBAHNHOF,
                    istVerwaltungsstandort = true)
                val normal = cache.objekt(basis)
                val auswahl = cache.objekt(basis.copy(zustand = ObjektDarstellungsZustand.AUSGEWAEHLT))
                val zerstoert = cache.objekt(basis.copy(zustand = ObjektDarstellungsZustand.ZERSTOERT))
                val blau = cache.objekt(basis.copy(farbe = Color.Blue))
                assertEquals(4, setOf(normal, auswahl, zerstoert, blau).size)
                val kern = cache.kern(basis)
                val licht = Gebaeudelicht(loader)
                val kegel = licht.kegel()
                assertNotEquals(kern, kegel)
                repeat(20) { revision ->
                    repeat(1000) { index ->
                        val typ = basis.copy(name = "Gebäude $index Revision $revision",
                            infos = listOf(SpielObjektInfoEintrag("Revision", revision.toString())),
                            spieler = setOf("Spieler ${index % 7}"))
                        assertEquals(normal, cache.objekt(typ))
                        assertEquals(kern, cache.kern(typ))
                        assertEquals(kegel, licht.kegel())
                    }
                    licht.aktualisieren(HimmelsDarstellung.fuerNachtFortschritt((revision % 11) / 10f))
                }
                assertEquals(normal, cache.objekt(basis))
                assertEquals(kern, cache.kern(basis))
                assertEquals(kegel, licht.kegel())
                val wasser = WasserAnimation(loader)
                val meer = wasser.meer
                val binnen = wasser.binnen
                val brandung = wasser.brandung
                assertNotEquals(meer, binnen)
                repeat(1000) {
                    wasser.aktualisieren(it * 16_666_667L)
                    wasser.beleuchten((it % 11) / 10f)
                    assertEquals(meer, wasser.meer)
                    assertEquals(binnen, wasser.binnen)
                    assertEquals(brandung, wasser.brandung)
                }
                assertEquals(normal, cache.auflage(DreieckTyp("andere Metadaten", Color.Red,
                    metallisch = 0.3f, rauheit = 0.62f)))
                assertNotEquals(normal, cache.auflage(DreieckTyp("Rauer", Color.Red,
                    metallisch = 0.3f, rauheit = 0.9f)))
            }
        }
    }
}
