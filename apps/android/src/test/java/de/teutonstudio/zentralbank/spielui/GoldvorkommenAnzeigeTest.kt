package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import de.teutonstudio.zentralbank.spielbrett.*
import org.junit.Assert.*
import org.junit.Test

class GoldvorkommenAnzeigeTest {
    @Test fun nachAbrissBleibtNurDasErschoepfteVorkommenUnsichtbar() {
        val z=erstelleSchnellspiel(3)
        val ich=z.spieler.first().id
        val k=requireNotNull(z.kapitel)
        val feld=k.goldfelder!!.first().feld
        val mine=Bau(1,ich,BauteilTyp.GOLDMINE,feld=feld,modern=true,grubengold=2)
        fun objekte(rest: Int, bauten: List<Bau>) = z.copy(kapitel=k.copy(bauten=bauten,
            goldfelder=listOf(Goldfeld(feld,12,rest,erschlossen=true)))).kapitelsicht(ich)
            .kapitelbrett().feldObjekte.filter { it.position==feld.zu3DPosition() }
        assertEquals(SpielbrettModellAsset.GOLDMINE,objekte(0,listOf(mine)).single().typ.modellAsset)
        assertTrue(objekte(0,emptyList()).isEmpty())
        assertEquals(SpielbrettModellAsset.VORKOMMEN_GOLD,objekte(1,emptyList()).single().typ.modellAsset)
    }

    @Test fun hoverEnthaeltDieReichweiteErstNachFertigstellung() {
        val z=erstelleSchnellspiel(3)
        val ich=z.spieler.first().id
        val k=requireNotNull(z.kapitel)
        val feld=k.goldfelder!!.first().feld
        val grube=Bau(1,ich,BauteilTyp.GOLDMINE,feld=feld)
        fun hover(b: Bau, rest: Int?, bekannt: Boolean=true): String? {
            val stand=k.copy(bauten=listOf(b),goldfelder=listOf(Goldfeld(feld,rest?.let { 12 },rest,erschlossen=bekannt)))
            val modell=z.copy(kapitel=stand).kapitelsicht(ich).kapitelbrett()
            return modell.feldObjekte.flatMap { it.typ.strategieInfos }.singleOrNull { it.bezeichnung=="Vorkommen" }?.wert
        }
        assertNull(hover(grube.copy(imBau=true),12,false))
        assertNull(hover(grube.copy(imBau=true),null,false))
        assertTrue(hover(grube,12)!!.contains("12 Förderrunden"))
        assertTrue(hover(grube.copy(modern=true),11)!!.contains("6 Förderrunden"))
        assertTrue(hover(grube.copy(modern=true,pausiert=true),1)!!.startsWith("1 Förderrunde ·"))
        assertEquals("Goldvorkommen erschöpft",hover(grube,0))
        assertEquals("Unerschöpflich · 1 kg je Runde",hover(grube.copy(modern=true),null))
    }
}
