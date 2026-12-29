package de.teutonstudio.zentralbank.anwendung

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel

/** Kompakte Übung kurz vor der ersten Schwelle. Alle Buchungen laufen über die normale Sitzung. */
object KapitelLernpartie {
    val schritte = listOf(
        listOf(Auftrag(ANGEBOT, geben=GOLD, nehmen=FISCH), Auftrag(ENDE)),
        listOf(Auftrag(ANNEHMEN,4), Auftrag(ENDE)),
        listOf(Auftrag(WAEHLEN,1)),
        listOf(Auftrag(BESTAETIGEN)),
        listOf(Auftrag(PRAEGEN,menge=8), Auftrag(ENDE)),
        listOf(Auftrag(WAEHLEN,2), Auftrag(BESTAETIGEN), Auftrag(PRAEGEN,menge=11),
            Auftrag(IMPORT,3,geben=KOHLE), Auftrag(ENDE)),
        listOf(Auftrag(VERKAUFEN)),
    )

    fun start(): SpielZustand {
        val welt = erstelleSchnellspiel(42)
        val personen = listOf("Anna","Bert").map { name -> Spieler(SpielerId(name),name) }
        val orte = welt.karte!!.startplaetze(welt.spieler.size)
        val links = orte.first()
        val rechts = orte.maxBy { it.ecke!!.gitterAbstand(links.ecke!!) }
        val lager = mapOf(NAHRUNG to 9, STAMM to 3, KOHLE to 6, BRETTER to 4, ZIEGEL to 4, GOLD to 10)
        val bauten = listOf(
            Bau(1,personen[0].id,BauteilTyp.GROSSBAHNHOF,ecke=links.ecke,lager=lager),
            Bau(2,personen[1].id,BauteilTyp.GROSSBAHNHOF,ecke=rechts.ecke,lager=lager+(FISCH to 1)),
            Bau(3,personen[1].id,BauteilTyp.HAFEN,ecke=welt.karte!!.landNachPosition.keys.asSequence()
                .flatMap { it.ecken() }.first { welt.karte!!.kueste(it) && it.gitterAbstand(rechts.ecke!!)>=4 &&
                    it.gitterAbstand(links.ecke!!)>=4 },lager=mapOf(STAMM to 4)),
        )
        val buch = (grundwaren-FISCH).fold(Tauschbuch()) { h,w ->
            h.buchen(Tausch(102,205,GOLD,1,w,1),true)
        }.aktualisieren(102,206,true)
        val k = Kapitelstand(bauten=bauten,nummer=4,reiche=personen.associate { it.id to Reich() },handel=buch,
            gold=Goldbilanz(anfang=38,ausland=18,proben=List(5) { Bruch.von(99,10000) },entdeckt=true))
        val anna = personen.first().id
        return welt.copy(spielabschnitt=Spielabschnitt.REGULAER,rundeNullRestbestand=null,spieler=personen.mapIndexed { i,p -> p.copy(rohstoffe=bauten[i].lager) },
            kapitel=k, rundenzähler=103, aktiverSpieler=anna, zugStatus=ZugStatus(207,anna,ZugPhase.Zug))
    }

    fun stand(schritt: Int): SpielZustand {
        require(schritt in 0..schritte.size)
        val sitzung = SpielSitzung(start())
        for (auftrag in schritte.take(schritt).flatten()) {
            sitzung.aktionAnwenden(sitzung.zustand.auftrag(auftrag)).getOrThrow()
        }
        return sitzung.zustand
    }
}
