package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import kotlinx.serialization.Serializable
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.AussenhandelsAuswertung
import de.teutonstudio.zentralbank.fachlogik.ereignis.AussenhandelsArt
import java.math.BigInteger

/** Einzelabschluss aus Sicht des Anbieters, beim Außenhandel aus Sicht des eigenen Reichs.
 * Eine fehlende Ware steht für die Zahlung des Gesamtbetrags im damaligen Standard. */
@Serializable
data class KapitelHandelsbeleg(
    val runde: Int, val zug: Long, val standard: Standard, val spieler: SpielerId,
    val geben: Rohstoff? = null, val menge: Int = 0,
    val nehmen: Rohstoff? = null, val gegenmenge: Int = 0,
    val betrag: Geld = Geld.NULL, val ort: Int? = null, val partner: SpielerId? = null,
    val unterschrift: String = "", val gegenzeichnung: String = "",
)

private fun Buchung.inlandshandel(angebot: Auftrag, von: SpielerId, an: SpielerId, gegenzeichnung: String) {
    // Beim Annehmen im eigenen Zug rechnet der Zugspieler aus der Gegenrichtung ab.
    tauschen(if (s==von) angebot else angebot.umgekehrt(von))
    val beleg = KapitelHandelsbeleg(runde,zug,standard,von,
        angebot.geben,if (angebot.geben==null) 0 else angebot.menge,
        angebot.nehmen,if (angebot.nehmen==null) 0 else angebot.gegenmenge,
        angebot.betrag,partner=an,unterschrift=angebot.unterschrift,gegenzeichnung=gegenzeichnung)
    k=k.copy(handelsarchiv=k.handelsarchiv+beleg)
}

val Kapitelstand.handelswaren: List<Rohstoff> get() = if (standard != ROHSTOFF) Rohstoff.entries
    else (grundwaren + GOLD).filter { gold.entdeckt || it != KOHLE && it != EISEN }

fun Kapitelstand.stegpaket(von: Rohstoff, nach: Rohstoff, pakete: Int): Pair<Int,Int>? {
    if (standard!=ROHSTOFF || von==GOLD || nach==GOLD) return null
    return gebuchtesStegpaket(von,nach,pakete,false)
}

// Alte Spielstände enthalten auch Goldgeschäfte mit einfachem oder doppeltem Aufschlag.
internal fun Kapitelstand.gebuchtesStegpaket(von: Rohstoff, nach: Rohstoff, pakete: Int, doppelterGoldaufschlag: Boolean): Pair<Int,Int>? {
    if (pakete<=0 || standard==FIAT || von==nach || von !in handelswaren || nach !in handelswaren) return null
    if ((von==GOLD || nach==GOLD) && standard!=ROHSTOFF) return null
    val (x,y) = handel.kurs(von,nach)?.steg(doppelterGoldaufschlag) ?: return null
    return Math.multiplyExact(x,pakete) to Math.multiplyExact(y,pakete)
}

fun Kapitelstand.punkte(s: SpielerId? = null) = bauten.filter {
    (s==null || s==it.besitzer) && it.hafen && (it.modern || muenzamt!=null) && it.versorgt && !blockiert(it)
}.sumOf { if(it.gross) 2L else 1L }.toInt()

/** Die Stege stellen gemeinsam Handelsplätze. Abgerechnet wird am gewählten Standort. */
data class Steghandel(val stege: List<Bau>, val paare: Set<Pair<Rohstoff,Rohstoff>>) {
    val belegt get() = paare.size
    val plaetze get() = 2*stege.size
    val frei get() = (plaetze-belegt).coerceAtLeast(0)
    fun ergaenzt(von: Rohstoff, nach: Rohstoff) = (von to nach) in paare
}

fun Kapitelstand.steghandel(wer: SpielerId): Steghandel {
    val stege=von(wer).filter { standard!=FIAT && it.hafen && !it.modern && !it.zerstoert && it.versorgt && !blockiert(it) }
    val paare=reiche[wer]?.zugbuch.orEmpty().filter { it.vorgang==STEGTAUSCH }
        .mapTo(mutableSetOf()) { requireNotNull(it.geben) to requireNotNull(it.nehmen) }
    return Steghandel(stege,paare)
}

// Nur für die Wiedergabe alter Renovierungen und die Abrechnung bestehender Einlagen.
internal fun Buchung.alteBankUmstellen(b: Bau) {
    for((id,kg) in b.einlagen) {
        if (k.muenzamt!=null && kg>0) {
            praegen(id,kg.toLong())
            continue
        }
        geld(id,Geld.mark(kg.toLong()))
        gold(gold.copy(bank=Math.addExact(gold.bank,kg.toLong())))
    }
    aendere(k.bau(b.id).copy(modern=true,kipper=k.muenzamt!=null,einlagen=emptyMap()))
}

internal fun Buchung.ausland(wert: Geld) {
    if (k.muenzamt!=null) return muenzhandel(wert)
    var saldo=z.auslandskonto-wert
    if(standard==GOLDSTANDARD && saldo<Geld.NULL) {
        val kg=((-saldo).centWert+99.toBigInteger()) / 100.toBigInteger()
        val menge=kg.longValueExact()
        gold(gold.copy(bank=Math.addExact(gold.bank,menge),ausland=(gold.ausland-menge).coerceAtLeast(0)))
        saldo+=Geld.mark(menge)
    }
    z=z.copy(auslandskonto=saldo)
    geld(s,wert)
}

/** Ein Angebot reserviert noch keine Ware. Die Vorschau kann daher den bereits
 * berechneten Vorrat verwenden, die Buchung ermittelt ihn am aktuellen Spielstand. */
fun Kapitelstand.pruefeMarktangebot(a: Auftrag, anbieter: Spieler, verfuegbar: (Rohstoff)->Int) {
    standard.pruefeHandelsart(a)
    pruefeDeckung(a,anbieter,verfuegbar)
}

private fun Kapitelstand.pruefeDeckung(a: Auftrag, anbieter: Spieler, verfuegbar: (Rohstoff)->Int) {
    require(a.vorgang==ANGEBOT && a.menge>0 && a.gegenmenge>0)
    require(a.partner==null || a.partner!=anbieter.id && a.partner in reiche)
    val w=a.geben
    if (w==null) {
        require(standard!=ROHSTOFF && a.nehmen in handelswaren && a.betrag>Geld.NULL) { "Ungültiges Kaufangebot." }
        require(anbieter.geldkonto>=a.betrag) { "Guthaben reicht nicht aus." }
        return
    }
    require(w!=a.nehmen) { "Wähle zwei verschiedene Rohstoffe." }
    require(w in handelswaren && (a.nehmen==null || a.nehmen in handelswaren)) { "Rohstoff noch nicht entdeckt." }
    require(a.nehmen!=null && a.betrag==Geld.NULL || standard!=ROHSTOFF && a.nehmen==null && a.betrag>Geld.NULL)
    require(standard!=FIAT || a.nehmen==null || w!=GOLD && a.nehmen!=GOLD) { "Gold wird nur gegen Mark gehandelt." }
    val planbar=verfuegbar(w)
    if (a.menge>planbar) throw Rohstoffmangel(w,a.menge,planbar)
}

internal fun Buchung.handeln(a: Auftrag) {
    val n=a.menge
    val kg=n.toLong()
    val betrag=Geld.mark(kg)
    val index=a.id
    require(a.gegenzeichnung.isEmpty() || a.vorgang==DIREKTTAUSCH)
    require(a.unterschrift.isEmpty() || Unterschrift.gueltig(a.unterschrift))
    when(a.vorgang) {
        DIREKTTAUSCH -> {
            val partner = requireNotNull(a.partner)
            require(partner!=s && partner in k.reiche)
            a.pruefeTausch(k)
            require(Unterschrift.gueltig(a.unterschrift) && Unterschrift.gueltig(a.gegenzeichnung)) {
                "Beide Unterschriften sind erforderlich."
            }
            if (z.spieler.first { it.id==partner }.steuerung==SpielerSteuerung.BOT) {
                val antwort = z.botAntwort(a)
                require(antwort!=null && antwort.menge==a.menge && antwort.gegenmenge==a.gegenmenge && antwort.betrag==a.betrag) {
                    "Der Bot hat diesem Tausch nicht zugestimmt."
                }
            }
            if (a.antwortAuf!=null) ersetzeAngebot(a,s)
            inlandshandel(a,s,partner,a.gegenzeichnung)
        }
        FREIGEBEN, UMLAGERN -> {
            val b=aktuell(index)
            val w=requireNotNull(a.geben)
            val bestand=b.bestand(w)
            require(n<=bestand)
            if(a.vorgang==UMLAGERN) {
                val ziel=aktuell(a.ziel)
                require(b.id!=ziel.id && ziel in lager(s,k.zugang(b)?.id))
                require(ziel.platz-ziel.lager.values.sum()>=n)
                aendere(ziel.copy(lager=ziel.lager+(w to ziel.lager.getOrDefault(w,0)+n)))
            } else require(w!=GOLD) { "Gold darf nicht vernichtet werden." }
            val neu=b.entnehmeEingang(w,minOf(n,b.eingang(w)))
            aendere(neu.aendereLager(w,-(n-b.eingang(w)).coerceAtLeast(0)))
        }
        EINLAGERN,AUSLAGERN -> {
            val b=aktuell(index)
            require(b.typ==GESCHAEFTSBANK && !b.modern)
            val delta=if(a.vorgang==EINLAGERN) n else -n
            val neu=Math.addExact(b.einlagen.getOrDefault(s,0),delta)
            require(neu>=0)
            ware(GOLD,-delta)
            aendere(b.copy(einlagen=b.einlagen+(s to neu)))
        }
        PRAEGEN -> {
            require(k.muenzamt!=null)
            if (n>0) ware(GOLD,-n)
            praegen(s,kg)
        }
        SCHMELZEN -> schmelzen(a)
        VERKAUFEN -> {
            require(k.muenzamt==null) { "Gib dein Gold beim Münzpräger ab." }
            require(standard!=ROHSTOFF)
            verplane(mapOf(GOLD to n),index.takeIf { it!=0 })
            gold(gold.copy(bank=Math.addExact(gold.bank,kg)))
            val preis=if(standard==GOLDSTANDARD) betrag else requireNotNull(k.handel.ankauf(z.marktpreise))*n
            if(standard==FIAT) z=z.copy(bankkonto=maxOf(Geld.NULL,z.bankkonto-preis))
            geld(s,preis)
        }
        EINLOESEN -> {
            require(standard==GOLDSTANDARD && k.muenzamt==null && gold.bank>=kg)
            geld(s,-betrag)
            liefere(GOLD,n)
            gold(gold.copy(bank=gold.bank-kg))
        }
        SCHENKEN -> {
            require(reich.goldAngeboten) { "Biete das Gold zuerst einem Mitspieler an." }
            ware(GOLD,-n)
            gold(gold.copy(ausland=Math.addExact(gold.ausland,kg)))
            reich(reich.copy(goldAngeboten=false))
        }
        STEGTAUSCH -> {
            val ort=aktuell(index)
            val handel=k.steghandel(s)
            require(ort in handel.stege) { "Wähle einen versorgten Steg ohne Blockade." }
            val von=requireNotNull(a.geben)
            val nach=requireNotNull(a.nehmen)
            val neu=!handel.ergaenzt(von,nach)
            require(!neu || handel.frei>0) { "Alle ${handel.plaetze} Handelsplätze sind belegt. Bestehende Tauschrichtungen kannst du erweitern." }
            val (geben,nehmen)=requireNotNull(k.gebuchtesStegpaket(von,nach,n,doppelterGoldaufschlag)) {
                "Für dieses Warenpaar fehlt ein gültiger Stegkurs. Tauscht die Waren zuerst im Inland."
            }
            verplane(mapOf(von to geben),index)
            liefere(nach,nehmen,ort=index)
            // Ausgeführtes Gold bleibt Teil des Weltbestands. Beim Rückfluss zuerst
            // schon erfasstes Auslandsgold verwenden, damit kein Kilo doppelt zählt.
            if (von==GOLD) gold(gold.copy(ausland=Math.addExact(gold.ausland,geben.toLong())))
            if (nach==GOLD) gold(gold.copy(ausland=(gold.ausland-nehmen).coerceAtLeast(0L)))
            if (von==GOLD) goldbewegung(exportiert=geben.toLong())
            if (nach==GOLD) goldbewegung(importiert=nehmen.toLong())
            // Nur das erste Paket einer Richtung belegt einen Platz. Einzelbelege
            // für Preise und die jeweiligen Lagerbewegungen bleiben erhalten.
            val belegung=if (neu) k.stegAuftraege+(index to (k.stegAuftraege.getOrDefault(index,0)+1)) else k.stegAuftraege
            val beleg=KapitelHandelsbeleg(runde,zug,standard,s,von,geben,nach,nehmen,ort=index)
            k=k.copy(stegAuftraege=belegung,handelsarchiv=k.handelsarchiv+beleg,handel=k.handel.buchen(
                Tausch(runde,zug,von,geben,nach,nehmen,index),standard==ROHSTOFF,gekuerzteTauschkurse))
        }
        IMPORT,EXPORT -> {
            val ort=aktuell(index)
            require((ort.modern || k.muenzamt!=null) && ort.hafen && ort.versorgt && !k.blockiert(ort))
            val w=requireNotNull(a.geben)
            require(w!=GOLD)
            val art=if(a.vorgang==IMPORT) AussenhandelsArt.IMPORT else AussenhandelsArt.EXPORT
            val verlauf=if(a.vorgang==IMPORT) k.importe else k.exporte
            val bisher=verlauf.getOrDefault(w,0)
            val summe=AussenhandelsAuswertung.gesamtpreis(requireNotNull(z.marktpreise[w]) { "Marktpreis fehlt." },n,k.punkte(s),art,bisher)
            if (a.vorgang==IMPORT) liefere(w,n,ort=index) else verplane(mapOf(w to n),index)
            ausland(if(a.vorgang==IMPORT) -summe else summe)
            val neu=verlauf+(w to bisher+kg)
            k=if(a.vorgang==IMPORT) k.copy(importe=neu) else k.copy(exporte=neu)
            val beleg=if (a.vorgang==IMPORT)
                KapitelHandelsbeleg(runde,zug,standard,s,nehmen=w,gegenmenge=n,betrag=summe,ort=index)
            else KapitelHandelsbeleg(runde,zug,standard,s,geben=w,menge=n,betrag=summe,ort=index)
            k=k.copy(handel=k.handel.umsatz(w,n,summe),handelsarchiv=k.handelsarchiv+beleg)
        }
        ANGEBOT,KREDIT,ANLEIHE -> {
            require(a.partner==null || a.partner!=s && a.partner in k.reiche)
            require(a.unterschrift.isEmpty() || a.istWarenhandel && a.partner!=null)
            if (a.antwortAuf!=null) ersetzeAngebot(a,s)
            if (a.vorgang==ANGEBOT) {
                k.pruefeDeckung(a,z.spieler.first { it.id==s }) { w ->
                    val rest=if (w==GOLD) reich.ueberhang else 0
                    val quellen=if (w==GOLD) eigene else lager(s,null)
                    val bestand=quellen.sumOf { it.bestand(w) }+rest
                    if (bestand>=n) bestand else planbarerVorrat(setOf(w)).getValue(w)
                }
                if (a.geben==GOLD) reich(reich.copy(goldAngeboten=true))
            } else {
                require(standard!=ROHSTOFF && a.laufzeit in 1..10000 && a.zinsBp in 0..10000)
                require(a.geben==GOLD && standard==GOLDSTANDARD || a.geben==null && a.betrag>Geld.NULL)
                if(a.vorgang==ANLEIHE && a.bestaetigt) {
                    if (a.id != 0) return bankanleihe(a)
                    // Alte gespeicherte Emissionen hatten weder Filiale noch Platz.
                    require(standard==FIAT && eigene.any { it.typ==GESCHAEFTSBANK && it.modern && k.zugang(it)?.versorgt==true })
                    geld(s,a.betrag)
                    val schuld=Schuld(nummer(),s,null,runde+a.laufzeit,a.betrag,false,a.zinsBp,
                        ausgabe=AnleiheAusgabe(runde,standard))
                    k=k.copy(schulden=k.schulden+schuld)
                    return
                }
            }
            val gebot=Gebot(nummer(),s,runde+a.laufzeit.coerceIn(1,10000),a)
            k=k.copy(angebote=k.angebote+gebot)
        }
        ANNEHMEN,STORNO -> {
            val g=k.angebote.single { it.id==index }
            k=k.copy(angebote=k.angebote-g)
            if(a.vorgang==STORNO) { require(g.von==s); return }
            val v=g.angebot
            require(g.von!=s && (v.partner==null || v.partner==s))
            if(v.vorgang!=ANGEBOT) {
                val schuldner=if(v.vorgang==ANLEIHE) g.von else s
                val geber=if(schuldner==s) g.von else s
                val wert=if(v.geben==GOLD) Geld.mark(v.menge.toLong()) else v.betrag
                if(v.geben==GOLD) { ware(GOLD,-v.menge,geber); liefere(GOLD,v.menge,schuldner) }
                else ueberweise(geber,schuldner,wert)
                val vertrag=Schuld(nummer(),schuldner,geber,runde+v.laufzeit,wert,v.geben==GOLD,v.zinsBp,
                    ausgabe=if (v.vorgang==ANLEIHE) AnleiheAusgabe(runde,standard) else null)
                k=k.copy(schulden=k.schulden+vertrag)
                return
            }
            if (v.unterschrift.isNotEmpty() && z.spieler.first { it.id==s }.steuerung==SpielerSteuerung.MENSCH)
                require(Unterschrift.gueltig(a.unterschrift)) { "Bitte den Handel gegenzeichnen." }
            handelsantwort(g,true)
            inlandshandel(v,g.von,s,a.unterschrift)
        }
        TILGEN -> {
            val d=k.schulden.single { it.id==index && it.von==s }
            var summe=d.tilgungsbetrag(runde)
            var goldKg=0
            if(d.inGold && standard==GOLDSTANDARD) {
                goldKg=(summe.centWert / 100.toBigInteger()).intValueExact()
                ware(GOLD,-goldKg)
                liefere(GOLD,goldKg,requireNotNull(d.an))
                summe-=Geld.mark(goldKg.toLong())
            } else if(d.inGold) summe=Geld.cent(summe.centWert*z.marktpreise.getValue(GOLD).centWert/100.toBigInteger())
            if(d.an!=null) ueberweise(s,d.an,summe) else {
                geld(s,-summe)
                z=z.copy(bankkonto=z.bankkonto+summe)
            }
            val archiv=if (d.ausgabe==null) k.getilgteAnleihen else
                k.getilgteAnleihen+d.mitZahlung(AnleiheZahlung(runde,standard,summe,tilgung=true,goldKg=goldKg))
            k=k.copy(schulden=k.schulden-d,getilgteAnleihen=archiv)
        }
        else -> error("Unbekannter Handelsauftrag")
    }
}

