package de.teutonstudio.zentralbank.spielui

import androidx.compose.runtime.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class KapitelZugendeTest {
    private class OhneAnsicht : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun onClear() = Unit
    }

    @Test fun dieselbeTasteVerwendetNachUmplanungDieNeueWarnungUndDenAktuellenAbsender() = runBlocking {
        val recomposer = Recomposer(coroutineContext + BroadcastFrameClock())
        val composition = Composition(OhneAnsicht(),recomposer)
        val luecke = Versorgungsluecke(setOf(1),Rohstoff.NAHRUNG,1,0,2,2)
        val gedeckt = KapitelZugplan(emptyMap(),emptyMap(),emptyMap(),emptyMap(),emptyMap(),emptyList(),null)
        val auftraege = mutableListOf<Pair<Int,Auftrag>>()
        lateinit var taste: ()->Unit
        lateinit var warnung: MutableState<Boolean>
        fun anzeigen(plan: KapitelZugplan, zug: Int) {
            composition.setContent {
                val dialog = remember(zug,plan) { mutableStateOf(false) }
                val aktion = rememberZugende(plan,{ dialog.value=true }) { auftraege += zug to it }
                SideEffect {
                    taste=aktion
                    warnung=dialog
                }
            }
        }
        try {
            anzeigen(gedeckt.copy(engpaesse=listOf(luecke)),1)
            val klick = taste
            val vorher = warnung
            anzeigen(gedeckt.copy(engpaesse=listOf(luecke.copy(lager=1))),1)
            assertNotSame(vorher,warnung)
            klick()
            assertFalse(vorher.value)
            assertTrue(warnung.value)
            assertTrue(auftraege.isEmpty())
            anzeigen(gedeckt.copy(ueberschuesse=mapOf(1 to mapOf(Rohstoff.WOLLE to 2))),1)
            klick()
            assertTrue(warnung.value)
            assertTrue(auftraege.isEmpty())
            anzeigen(gedeckt,1)
            klick()
            assertFalse(warnung.value)
            anzeigen(gedeckt,2)
            klick()
            assertEquals(listOf(1 to Auftrag(Vorgang.ENDE),2 to Auftrag(Vorgang.ENDE)),auftraege)
            assertSame(klick,taste)
        } finally {
            composition.dispose()
            recomposer.close()
        }
    }
}
