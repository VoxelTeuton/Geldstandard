package de.teutonstudio.zentralbank.simulation

import de.teutonstudio.zentralbank.anwendung.BotKoordinator
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis.KapitelGebucht
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel

/** Reproduzierbare Botpartie mit Bilanz und Wiederaufbau aus dem Ereignisverlauf. */
internal fun kapitelSimulation(
    seed: Long, runden: Int, banktest: Boolean = false,
    beiBankabschluss: ((SpielZustand, SpielZustand) -> Unit)? = null,
    statistik: Schadensstatistik? = null, duell: Boolean = false,
    ausgabe: (String) -> Unit = ::println,
): SpielZustand {
    require(runden>0)
    val schnell=erstelleSchnellspiel(seed)
    val basis=if (duell) schnell.copy(spieler=schnell.spieler.take(2)).kapitelStart(seed=seed) else schnell
    val start=basis.copy(spieler=basis.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) })
    val sitzung=SpielSitzung(start)
    val bots=BotKoordinator(sitzung)
    var anfragen=0
    var gekuerzt=0
    var anleihen=0
    var volumen=Geld.NULL
    var spitze=Geld.NULL
    var botAnleihen=0
    var umbauten=0
    var hafenneubauten=0
    var fiatImporte=0
    var fiatExporte=0
    var privat=0
    var importe=0
    var exporte=0
    var vorher=0L
    var letzteRunde=0
    var standard=Standard.ROHSTOFF
    fun protokoll() {
        val z=sitzung.zustand
        val k=requireNotNull(z.kapitel)
        val fehlen=grundwaren-k.handel.goldpreise().keys
        val offen=k.reiche.values.sumOf { it.offen.size }
        val ruhe=k.bauten.count { it.ecke!=null && !it.versorgt }
        val gold=k.goldanteil()
        val ausland=java.math.BigDecimal.valueOf(gold.auslandMg,6).stripTrailingZeros().toPlainString().replace('.',',')
        val anteil="%.2f".format(java.util.Locale.GERMANY,gold.anteil*100)
        ausgabe("Seed $seed · Runde ${z.rundenzähler} · ${k.standard.titel} · " +
            "Gold in kg bei Spielern ${k.spielergold()}, Banken ${k.gold.bank}, Ausland $ausland von ${gold.gesamtMg/MG_PRO_KG} kg ($anteil %) · " +
            "Förderprognose ${k.prognose()} kg · fehlende Preise $fehlen · offene Lkw $offen · " +
            "unversorgte Standorte $ruhe · ${sitzung.botFortschritt.meldung.orEmpty()}")
    }
    while(sitzung.zustand.rundenzähler<runden && sitzung.zustand.ergebnis==null) {
        val vor=sitzung.zustand
        val stand=requireNotNull(vor.kapitel)
        val index=sitzung.fachEreignisse.size
        // Feste Nachfrage nur im Vergleichslauf, unabhängig vom normalen Botverhalten.
        if (banktest && stand.standard==Standard.FIAT && vor.rundenzähler%10==0) {
            val id=requireNotNull(vor.aktiverSpieler)
            val bauten=stand.von(id)
            val bank=bauten.firstOrNull { it.typ==BauteilTyp.GESCHAEFTSBANK && it.modern &&
                stand.bankplaetze(it).any { platz -> platz.verfuegbar } }
            if (bank!=null) {
                val platz=stand.bankplaetze(bank).first { it.verfuegbar }.nummer
                val wunsch=vor.schuldenregister(id).einzelgrenze
                anfragen++
                val angebot=vor.bankangebot(bank.id,platz,wunsch,5)
                if (angebot.maximum>Geld.NULL) {
                    if (angebot.maximum<wunsch) gekuerzt++
                    val auftrag=angebot.auftrag.copy(betrag=angebot.maximum)
                    sitzung.aktionAnwenden(vor.auftrag(auftrag)).getOrThrow()
                }
            }
        }
        val botStart=sitzung.fachEreignisse.size
        check(bots.schritt()) { protokoll(); "Spielzug wurde nicht abgeschlossen." }
        val z=sitzung.zustand
        statistik?.erfasse(vor,z)
        if (beiBankabschluss!=null && stand.schulden.any { it.von==vor.aktiverSpieler && it.bank!=null }) {
            val zug=sitzung.fachEreignisse.drop(index)
            check((zug.last() as KapitelGebucht).buchung.vorgang==Vorgang.ENDE)
            beiBankabschluss(zug.dropLast(1).fold(vor,KapitelRegeln::anwenden),z)
        }
        if (stand.standard!=Standard.ROHSTOFF) {
            val gold=stand.standard==Standard.GOLDSTANDARD
            var offen=stand.schulden.filter { it.bank!=null }.fold(Geld.NULL) { summe,d -> summe+d.betrag }
            val ereignisse=sitzung.fachEreignisse
            for (i in index until ereignisse.size) {
                val e=ereignisse[i] as KapitelGebucht
                when (e.buchung.vorgang) {
                    Vorgang.IMPORT -> if (gold) importe+=e.buchung.menge else fiatImporte+=e.buchung.menge
                    Vorgang.EXPORT -> if (gold) exporte+=e.buchung.menge else fiatExporte+=e.buchung.menge
                    Vorgang.BAU -> if (!gold && e.buchung.bau==BauteilTyp.HAFEN) hafenneubauten++
                    Vorgang.RENOVIEREN -> if (stand.bauten.any { it.id==e.buchung.id && it.hafen }) umbauten++
                    Vorgang.ANLEIHE -> if (!gold && e.buchung.bestaetigt) {
                        if (i>=botStart) botAnleihen++
                        anleihen++
                        volumen+=e.buchung.betrag
                        offen+=e.buchung.betrag
                        spitze=maxOf(spitze,offen)
                    }
                    Vorgang.ANNEHMEN -> if (gold && stand.angebote.any { it.id==e.buchung.id && it.angebot.vorgang==Vorgang.ANLEIHE }) privat++
                    else -> Unit
                }
            }
        }
        if(z.rundenzähler==letzteRunde) continue
        letzteRunde=z.rundenzähler
        val k=requireNotNull(z.kapitel)
        val gesamt=k.spielergold()+k.gold.bank+k.gold.ausland
        check(gesamt>=vorher) { protokoll(); "Goldbilanz ist gesunken." }
        if (stand.muenzamt!=null && k.standard==Standard.FIAT) {
            // Der Münzrest entfällt bei der Reform. Gold ausgeschiedener Reiche kommt erst danach hinzu.
            val zug=sitzung.fachEreignisse.drop(index)
            check((zug.last() as KapitelGebucht).buchung.vorgang==Vorgang.ENDE)
            val vorEnde=zug.dropLast(1).fold(vor,KapitelRegeln::anwenden)
            val ausland=requireNotNull(vorEnde.kapitel).goldanteil().auslandMg
            val wechsel=k.wechsel.last()
            check(ausland/MG_PRO_KG+wechsel.bankgold+wechsel.spielergold==gesamt)
            val pruefung=Goldanteil(ausland,gesamt*MG_PRO_KG)
            check(pruefung.bereit)
            ausgabe("Reform in Runde $letzteRunde · AuslandMg=$ausland GesamtKg=$gesamt " +
                "Hauptbahnhoefe=${k.reiche.size} Hafenpunkte=${wechsel.hafenpunkte}")
        }
        if(k.standard!=standard || letzteRunde%20==0 || letzteRunde==runden) protokoll()
        vorher=gesamt
        standard=k.standard
    }
    check(sitzung.alsGespeichertesSpiel(7,seed).aktuellerZustand()==sitzung.zustand) { "Abweichung nach Wiederaufbau" }
    val ende=sitzung.zustand
    val k=requireNotNull(ende.kapitel)
    val guthaben=ende.spieler.fold(Geld.NULL) { summe,spieler -> summe+spieler.geldkonto }
    val ausfaelle=k.reiche.values.sumOf { it.zahlungsausfaelle }
    val rest=k.schulden.fold(Geld.NULL) { summe,d -> summe+d.betrag }
    ausgabe("Goldstandard · Warenimporte=$importe Warenexporte=$exporte PrivateAnleihekaeufe=$privat")
    val haefen=k.bauten.filter { it.hafen && it.modern }
    val aktiv=haefen.count { it.versorgt && !k.blockiert(it) && !it.zerstoert }
    ausgabe("Fiatstandard · Warenimporte=$fiatImporte Warenexporte=$fiatExporte BotBankanleihen=$botAnleihen " +
        "Stegumbauten=$umbauten Hafenneubauten=$hafenneubauten Haefen=${haefen.size} Aktiv=$aktiv Stege=${k.bauten.count { it.hafen && !it.modern }}")
    ausgabe("Banktest=$banktest Seed=$seed Runde=${ende.rundenzähler} Fiat=${k.wechsel.find { it.standard==Standard.FIAT }?.abRunde} " +
        "Testanfragen=$anfragen Anleihen=$anleihen VolumenCt=${volumen.centWert} SpitzeCt=${spitze.centWert} " +
        "Offen=${k.schulden.size} GuthabenCt=${guthaben.centWert} BankCt=${ende.bankkonto.centWert} " +
        "Gekuerzt=$gekuerzt Ausfaelle=$ausfaelle RestCt=${rest.centWert}")
    return ende
}

internal class Schadensstatistik {
    private var schaeden=0
    private var mehrfache=0
    private var bisFiat=0

    fun erfasse(vor: SpielZustand, nach: SpielZustand) {
        val stand=requireNotNull(vor.kapitel)
        // Pro Botzug nur die neu hinzugekommenen Vorfälle zählen, auch bei vollem Ereignisbuch.
        for ((id,reich) in requireNotNull(nach.kapitel).reiche) {
            val vorherige=stand.reiche.getValue(id)
            val alt=vorherige.schadenszahl(vor.rundenzähler)
            val neu=reich.schadenszahl(vor.rundenzähler)
            schaeden+=neu-alt
            if (alt<2 && neu>=2) mehrfache++
            if (stand.standard!=Standard.FIAT) bisFiat+=neu-alt
        }
    }

    override fun toString() = "Schaeden=$schaeden BisFiat=$bisFiat ReichsrundenMitMehrfachschaden=$mehrfache"
}
