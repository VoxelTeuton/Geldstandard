package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.spielbrett.modell
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset.*
import org.junit.Assert.*
import org.junit.Test

class NahrungsdialogTest {
    @Test fun metzgerZeigtFremdversorgungTrotzFehlenderEigenerFixkosten() {
        val ort=Bau(1,SpielerId("A"),BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0))
        val metzger=Bau(2,ort.besitzer,BauteilTyp.METZGER,feld=angrenzendeFelder(ort.ecke!!).first())
        val nachbar=ort.copy(id=3,ecke=KartenEcke(10,0))
        val k=Kapitelstand(bauten=listOf(ort,metzger,nachbar),fahrten=listOf(Fahrt(1,3,Fahrzeug.KUTSCHE)))
        val plan=KapitelZugplan(mapOf(1 to false,3 to true),emptyMap(),emptyMap(),emptyMap(),emptyMap(),emptyList(),null,
            eigenversorgung=setOf(3))
        assertEquals("Unversorgt",k.ringstatus(metzger,plan,1))
        val mitLauf=plan.copy(rezepte=mapOf(2 to listOf(metzger.typ.rezepte.first())))
        assertEquals("Unversorgt",k.copy(fahrten=emptyList()).ringstatus(metzger,mitLauf,1))
        assertEquals("1 Lauf für die Versorgung im Netz",k.ringstatus(metzger,mitLauf,1))
    }

    @Test fun marktplatzWechseltNurBeiEchtemVersorgungsausfall() {
        val markt=Bau(1,SpielerId("A"),BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0))
        val klein=markt.copy(versorgt=false)
        val gross=klein.copy(typ=BauteilTyp.GROSSBAHNHOF)
        assertEquals(MARKTPLATZ_UNVERSORGT,klein.modell())
        assertEquals(GROSSMARKTPLATZ_UNVERSORGT,gross.modell())
        assertEquals(MARKTPLATZ,klein.copy(versorgt=true).modell())
        assertEquals(GROSSMARKTPLATZ,gross.copy(versorgt=true).modell())
        assertEquals(SPIEL_BAHNHOF,klein.copy(modern=true).modell())
    }

    @Test fun nurNahrungsdefiziteUndLokaleReservenBeruecksichtigen() {
        val a=SpielerId("A")
        val markt=Bau(1,a,BauteilTyp.BAHNHOF,ecke=KartenEcke(0,0),lager=mapOf(WOLLE to 5))
        val hafen=Bau(2,a,BauteilTyp.HAFEN,ecke=KartenEcke(10,0),modern=true,lager=mapOf(MEHL to 2))
        val k=Kapitelstand(bauten=listOf(markt,hafen),reiche=mapOf(a to Reich()),standard=Standard.GOLDSTANDARD)
        val l=Versorgungsluecke(setOf(1),NAHRUNG,1,0,3,3)
        val frueh=l.copy(standorte=setOf(2),lager=5,runden=5)
        val plan=KapitelZugplan(emptyMap(),emptyMap(),emptyMap(),emptyMap(),emptyMap(),
            listOf(frueh,l.copy(ware=STAMM),l.copy(ertrag=1),l),null,lagerNachPlan=k.bauten)
        assertEquals(listOf(l,frueh),plan.nahrungsluecken())
        val vier=l.copy(runden=4).warnstufen("A")
        val drei=l.warnstufen("A")
        assertEquals(1,vier.size)
        assertEquals(1,(drei-vier.toSet()).size)
        assertEquals(drei,l.copy(runden=0).warnstufen("A"))
        assertTrue(drei.containsAll(vier))
        val tipps=k.nahrungstipps(plan,l)
        assertTrue(tipps.any { "Fischer" in it })
        assertFalse(tipps.any { "Importiere" in it || "Bäcker" in it })
        val andere=k.nahrungstipps(plan,frueh)
        assertTrue(andere.any { "Importiere" in it })
        assertTrue(andere.any { "Bäcker" in it })
        assertFalse(andere.any { "Fischer" in it })
        val mitRest=plan.copy(lagerNachPlan=listOf(markt.copy(lager=emptyMap()),hafen),
            ueberschuesse=mapOf(markt.id to mapOf(WOLLE to 3)))
        assertTrue(k.nahrungstipps(mitRest,l).any { "3 Wolle" in it && "Fischer" in it })
        assertFalse(k.nahrungstipps(mitRest,frueh).any { "Fischer" in it })
    }
}
