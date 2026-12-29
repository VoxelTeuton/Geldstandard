package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Standard.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug.*

val Standard.truppentyp get() = if (this == ROHSTOFF) RITTER else PANZER
val Kapitelstand.truppentypen get() = when {
    standard!=ROHSTOFF -> listOf(PANZER,PYROMANE)
    gold.entdeckt -> listOf(RITTER,PYROMANE)
    else -> listOf(PYROMANE)
}
fun Kapitelstand.truppentypenAm(ort: Bau) = if (ort.imBau) emptyList() else truppentypenAm(ort,moderneStandorte=true)

private fun Kapitelstand.truppentypenAm(ort: Bau, moderneStandorte: Boolean) = when {
    ort.ecke==null || ort.zerstoert -> emptyList()
    moderneStandorte && !ort.modern && standard!=ROHSTOFF -> truppentypen - PANZER
    standard!=ROHSTOFF && ort.modern && ort.hafen -> truppentypen + KRIEGSSCHIFF
    else -> truppentypen
}

val Truppe.marschkosten get() = when (mittel) {
    PANZER -> DIESEL
    KRIEGSSCHIFF -> SCHWEROEL
    else -> NAHRUNG
}
fun Spielkarte.landnachbarn(ecke: KartenEcke) = benachbarteEcken(ecke).filter {
    istSchienenkante(KartenKante.zwischen(ecke,it))
}
internal fun Spielkarte.seenachbarn(ecke: KartenEcke) = benachbarteEcken(ecke).filter {
    istBefahrbar(KriegsEinheitTyp.KRIEGSSCHIFF,KartenKante.zwischen(ecke,it))
}
fun Truppe.marschziele(welt: Spielkarte, k: Kapitelstand=Kapitelstand()): List<KartenEcke> {
    if (mittel==KRIEGSSCHIFF) return welt.seenachbarn(ecke)
    val netz=Marschwege(welt,k,mittel,besitzer)
    return benachbarteEcken(ecke).filter { netz.begehbar(KartenKante.zwischen(ecke,it)) }
}
fun SpielZustand.aufstellecken(ort: KartenEcke, mittel: Fahrzeug? = null): List<KartenEcke> {
    val k = requireNotNull(kapitel)
    val s = requireNotNull(aktiverSpieler)
    if (mittel==KRIEGSSCHIFF) return requireNotNull(karte).seenachbarn(ort).filter { ziel ->
        k.truppen.none { it.mittel==KRIEGSSCHIFF && it.kante==KartenKante.zwischen(ort,ziel) }
    }
    val netz=Marschwege(requireNotNull(karte),k,mittel ?: k.standard.truppentyp,s)
    return benachbarteEcken(ort).filter { ziel ->
        netz.begehbar(KartenKante.zwischen(ort,ziel)) &&
            k.truppen.none { it.mittel!=KRIEGSSCHIFF && it.ecke==ziel && k.feinde(s,it.besitzer) }
    }
}

private fun Kapitelstand.aussenfahrt(b: Bau) = fahrten.singleOrNull {
    it.nach==b.id && (it.mittel==KUTSCHE || it.mittel==LKW)
}

fun Kapitelstand.angriffsart(b: Bau): Vorgang? = when {
    b.zerstoert -> null
    b.ecke!=null -> BELAGERN
    b.typ==LAGER -> PLUENDERN
    b.typ.produktionsArt!=ProduktionsArt.KEINE && aussenfahrt(b)!=null -> EROBERN
    else -> null
}

fun Truppe.amBau(b: Bau) = mittel!=KRIEGSSCHIFF && (ecke==b.ecke || b.feld?.ecken()?.contains(ecke)==true)

/** Die gemeinsame Ecke zählt auch außerhalb aller Standortringe und ohne Verbindung. */
private fun Truppe.bewacht(b: Bau) =
    mittel!=PYROMANE && besitzer==b.besitzer && !b.zerstoert && amBau(b)

internal fun Kapitelstand.bewacht(b: Bau) = truppen.any { it.bewacht(b) }

fun Kapitelstand.ritterwache(b: Bau) = truppen.filter { it.mittel==RITTER && it.bewacht(b) }

/** Bis zu sechs Dreiecksfelder. Ein Standort auf der Ecke zählt gesondert. */
fun Kapitelstand.bewachteFelder(t: Truppe) = bauten.filter { it.feld!=null && t.bewacht(it) }

fun Kapitelstand.angriffsoptionen(t: Truppe, runde: Int): List<Pair<Bau,Vorgang>> = buildList {
    if (t.mittel==KRIEGSSCHIFF) return@buildList
    for (b in bauten) {
        if (!t.amBau(b) && !(t.belagert!=null && b.modern && b.typ==LAGER)) continue
        if (t.mittel==PYROMANE) {
            if (angriffssperre(t,b,runde,BRAND_LEGEN)==null) add(b to BRAND_LEGEN)
            continue
        }
        val art = angriffsart(b)
        if (art!=null && angriffssperre(t,b,runde,art)==null) add(b to art)
        if (angriffssperre(t,b,runde,ZERSTOEREN)==null) add(b to ZERSTOEREN)
    }
}

/** Ohne angegebene Ecke kann die KI bereits vor dem Marsch mögliche Ziele prüfen. */
fun Kapitelstand.brandsperre(wer: SpielerId, b: Bau, runde: Int, ecke: KartenEcke? = null,
                            ereignisseJeStandort: Boolean = true): String? = when {
    wer==b.besitzer || verbuendet(wer,b.besitzer) -> "Eigene und verbündete Betriebe sind geschützt."
    !b.brandziel(standard) -> if (standard==ROHSTOFF) "Wähle einen fertigen Produktionsbetrieb." else "Wähle ein fertiges Feldgebäude."
    freieEreignisse(b.besitzer,runde,ereignisseJeStandort)==0 -> "Dieses Reich kann in dieser Runde keinen weiteren Schaden erleiden."
    ecke!=null && ecke !in requireNotNull(b.feld).ecken() -> "Ziehe den Pyromanen an eine Ecke des Feldes."
    bewacht(b) -> "Der Betrieb wird bewacht."
    else -> null
}

/** Dieselben Voraussetzungen für den Gebäudering, die Truppenliste und die Buchung. */
fun Kapitelstand.angriffssperre(t: Truppe, b: Bau, runde: Int, art: Vorgang? = angriffsart(b),
                               ereignisseJeStandort: Boolean = true): String? {
    if (t.mittel==KRIEGSSCHIFF) return "Kriegsschiffe sperren feindliche Hafenzugänge."
    if (art==BRAND_LEGEN) {
        if (t.mittel!=PYROMANE) return "Dafür brauchst du einen Pyromanen."
        return brandsperre(t.besitzer,b,runde,t.ecke,ereignisseJeStandort)
    }
    if (t.mittel==PYROMANE) return "Pyromanen können nur Feuer legen."
    if (!feinde(t.besitzer,b.besitzer)) return "Ihr seid nicht im Krieg."
    if (b.zerstoert) return "Dieses Gebäude ist bereits zerstört."
    if (art==ZERSTOEREN) {
        if (b.feld==null) return "Standorte auf Ecken bleiben für die Belagerung erhalten."
        if (t.mittel!=RITTER) return "Nur Ritter zerstören gezielt. Panzer zerstören beim Marsch abseits der Schienen."
    } else if (art==null || art!=angriffsart(b)) return "Diese Aktion ist für das Gebäude nicht möglich."
    if (art==PLUENDERN && b.modern) {
        if (t.mittel!=PANZER || t.belagert==null || t.belagert!=zugang(b)?.id)
            return "Belagere zuerst den zugehörigen Standort mit einem Panzer."
    } else if (!t.amBau(b)) {
        return if (art==BELAGERN) "Ziehe einen Panzer auf den Standort." else "Ziehe eine Truppe an eine Ecke des Feldes."
    }
    val wache = truppen.firstOrNull { it.bewacht(b) }
    if (wache!=null) return "Besiege zuerst die Wache an der Ecke ${wache.ecke.x}, ${wache.ecke.y} · ${wache.mittel.truppenname} № ${wache.id}"
    return when {
        art==BELAGERN && t.mittel!=PANZER -> "Nur Panzer können belagern."
        art==BELAGERN && truppen.any { it.belagert==b.id } -> "Der Standort wird bereits belagert."
        art==PLUENDERN && t.gepluendert==runde -> "Diese Truppe hat in dieser Runde schon geplündert."
        art==PLUENDERN && b.lager.values.none { it>0 } -> "Das Lager ist leer."
        else -> null
    }
}

fun SpielZustand.beuteplatz(): Int = Buchung(this).lager(requireNotNull(aktiverSpieler),null)
    .sumOf { (it.platz-it.lager.values.sum()).coerceAtLeast(0) }

val Fahrzeug.truppenname get() = when (this) {
    PYROMANE -> "Pyromane"
    RITTER -> "Berittener Ritter"
    PANZER -> "Panzer"
    KRIEGSSCHIFF -> "Kriegsschiff"
    else -> error("Keine Landeinheit")
}
val Fahrzeug.truppenkosten get() = when (this) {
    PYROMANE -> mapOf(NAHRUNG to 1, WOLLE to 1, BRETTER to 2)
    RITTER -> mapOf(NAHRUNG to 2, WOLLE to 1, EISEN to 1)
    PANZER -> mapOf(STAHL to 3, DIESEL to 2)
    KRIEGSSCHIFF -> KriegsEinheitTyp.KRIEGSSCHIFF.bauKosten()
    else -> error("Keine Landeinheit")
}

internal fun Buchung.ausscheiden(id: SpielerId, sieger: SpielerId?) {
    require(sieger == null || k.hauptstadt(id) == null && k.feinde(id,sieger) && k.von(id).none { it.ecke != null })
    beendeHandelsbuendnisse(k.handelsbuendnisse.filterTo(mutableSetOf()) { it.enthaelt(id) })
    val gegner=k.gegner(id)
    if (sieger==null) {
        for (p in gegner) berichte(Kriegsereignis.Diplomatie(runde,id,p,Kriegsverlauf.AUFGABE),listOf(p))
    } else {
        berichte(Kriegsereignis.Diplomatie(runde,sieger,id,Kriegsverlauf.NIEDERLAGE),gegner.toList())
    }
    val allianzgegner = k.kriege.filter { it.international && it.b == id }.map { it.a }
    val orte=k.von(id)
    val ids=orte.map { it.id }.toSet() + k.truppen.filter { it.besitzer==id }.map { it.id }
    val goldmenge=k.reiche.getValue(id).ueberhang.toLong() + orte.sumOf { it.bestand(GOLD).toLong()+it.grubengold } +
        k.bauten.sumOf { it.einlagen.getOrDefault(id,0).toLong() }
    val bauten=k.bauten.mapNotNull { b ->
        val anteil=b.einlagen.getOrDefault(id,0)
        val neu=if(sieger==null) b.einlagen-id else (b.einlagen-id)+(sieger to Math.addExact(b.einlagen.getOrDefault(sieger,0),anteil))
        when {
            b.besitzer!=id -> b.copy(einlagen=neu.filterValues { it>0 })
            sieger==null -> null
            b.typ==GOLDMINE -> b.copy(besitzer=sieger,erobert=zug,goldIntegriert=false,einlagen=neu.filterValues { it>0 })
            else -> b.copy(besitzer=sieger,einlagen=neu.filterValues { it>0 })
        }
    }
    if(sieger==null) gold(gold.copy(ausland=gold.ausland+goldmenge))
    else {
        val erbe=k.reiche.getValue(sieger)
        reich(erbe.copy(ueberhang=Math.addExact(erbe.ueberhang,k.reiche.getValue(id).ueberhang)),sieger)
    }
    k=k.copy(bauten=bauten,reiche=k.reiche-id,kriege=k.kriege.filterNot { it.beteiligt(id) },
        lieferungen=k.lieferungen.filterNot { it.auflage.zahler==id || it.empfaenger==id },
        schutzbuendnisse=k.schutzbuendnisse.filterNotTo(mutableSetOf()) { it.enthaelt(id) },
        fahrten=k.fahrten.filterNot { it.von in ids || it.nach in ids },
        offeneGleise=k.offeneGleise.filterNot { it.von in ids },
        truppen=k.truppen.filterNot { it.besitzer==id }.map { if(it.belagert in ids) it.copy(belagert=null) else it },
        angebote=k.angebote.filterNot { it.von==id || it.angebot.partner==id }).ohneUeberholteAngebote()
    z=z.copy(ausgeschiedeneSpieler=z.ausgeschiedeneSpieler+id,ausscheidensReihenfolge=z.ausscheidensReihenfolge+id)
    aufrufeBeenden(id)
    for (gegner in allianzgegner) if (k.allianzGegen(gegner).isEmpty()) aufrufeBeenden(gegner)
    if (sieger != null) {
        for (bau in orte) if (bau.typ==GOLDMINE) goldmeldung(bau.id,Goldereignis.EROBERT,sieger)
        // Im laufenden Allianzkrieg bleiben bereits besiegte Mitglieder draußen.
        if (sieger in allianzgegner) {
            val r = k.reiche.getValue(sieger)
            reich(r.copy(verdraengt = r.verdraengt + id), sieger)
        } else internationaleReaktion(sieger,id)
    }
}

internal fun Buchung.belagerungen() {
    // Frühere Eroberungen und Bündnisse können weitere Belagerungen dieser Runde aufheben.
    for (id in k.truppen.filter { it.belagert != null }.map { it.id }) {
        val t = k.truppen.firstOrNull { it.id == id && it.belagert != null } ?: continue
        val b = k.bau(requireNotNull(t.belagert))
        val gueltig = t.mittel == PANZER && t.ecke == b.ecke && k.feinde(t.besitzer,b.besitzer)
        val weiter = gueltig && t.rest > 1
        k = k.copy(truppen = k.truppen.map {
            if (it.id != id) it else if (weiter) t.copy(rest = t.rest - 1) else t.copy(belagert = null, rest = 0)
        })
        if (!gueltig || weiter) continue
        if (b.typ == HAUPTBAHNHOF) {
            hauptbahnhofBesiegt(t.besitzer, b.besitzer)
            continue
        }
        val letzter=k.von(b.besitzer).none { it.ecke!=null && it.id!=b.id }
        val erobert=if (letzter) listOf(b)+k.von(b.besitzer).filterNot { it.id==b.id } else listOf(b)
        angriffsbericht(t.besitzer,t.mittel,Gebaeudeangriff.EROBERUNG,erobert,amRundenende=true)
        trenneStandort(b.id)
        aendere(b.copy(besitzer = t.besitzer))
        expandiere(t.besitzer, eroberungen = erobert.size)
        k = k.copy(fahrten = k.fahrten.filterNot { it.von == b.id || it.nach == b.id },
            offeneGleise = k.offeneGleise.filterNot { it.von == b.id })
        if (letzter) ausscheiden(b.besitzer,t.besitzer)
    }
}

internal fun Buchung.militaer(a: Auftrag, aufNachbarecke: Boolean, panzerschaeden: Boolean) {
    when(a.vorgang) {
        AUFGEBEN -> { require(!z.alleinspiel); ausscheiden(s,null); ende() }
        KRIEG,FRIEDEN -> {
            val p=requireNotNull(a.partner)
            require(p in k.reiche && p!=s)
            if(a.vorgang==KRIEG) {
                require(!k.feinde(s,p) && !k.verbuendet(s,p)) { "Ihr seid bereits im Krieg oder verbündet." }
                val hilfe=k.verteidiger(s,p)
                kriegeSetzen(k.kriege + Krieg(s,p) + hilfe.map { Krieg(s,it) })
                val erklaerung=z.kriegserklaerung(s,p)
                verkunden(erklaerung)
                konfliktFesthalten(Konfliktart.KRIEGSERKLAERUNG,erklaerung)
                for (partner in hilfe) {
                    verkunden(erklaerung.copy(an=partner,anlass=Kriegsanlass.BEISTAND,partner=p))
                    berichte(Kriegsereignis.Diplomatie(runde,partner,s,Kriegsverlauf.BEITRITT),listOf(p))
                }
            } else {
                require(k.feinde(s,p))
                require(!k.allianzkrieg(s,p)) { "Im Allianzkrieg gibt es weder Frieden noch Austritt." }
                kriegeSetzen(k.kriege.filterNot { it.beteiligt(s) && it.beteiligt(p) })
            }
        }
        EINHEIT -> {
            val standort=aktuell(a.id)
            val ort=requireNotNull(standort.ecke)
            val f=requireNotNull(a.fahrzeug)
            require(f != RITTER || gold.entdeckt) { "Berittene Ritter benötigen die Entdeckung von Eisen." }
            require(f in k.truppentypenAm(standort,moderneStandorte)) { "Diese Einheit ist an diesem Standort nicht verfügbar." }
            if (f==PYROMANE) require(a.ecke!=null) { "Wähle eine benachbarte Landecke." }
            if (f==KRIEGSSCHIFF) require(a.ecke!=null && aufNachbarecke && !k.blockiert(standort)) {
                "Wähle eine Seekante an einem freien Hafen."
            }
            val kante = a.ecke?.let { ziel ->
                if (f==KRIEGSSCHIFF) require(ziel in z.aufstellecken(ort,f)) { "Wähle eine freie Seekante." }
                else {
                    require(ziel in benachbarteEcken(ort) &&
                        Marschwege(welt,k,f,s,marschAufLinien).begehbar(KartenKante.zwischen(ort,ziel))) {
                        "Wähle eine erreichbare Nachbarecke."
                    }
                    require(!aufNachbarecke || k.truppen.none {
                        it.mittel!=KRIEGSSCHIFF && it.ecke==ziel && k.feinde(s,it.besitzer)
                    }) { "Dort stehen feindliche Truppen." }
                }
                KartenKante.zwischen(ort,ziel)
            }
            verplane(f.truppenkosten,a.id)
            val start=if (aufNachbarecke) requireNotNull(a.ecke) else ort
            val spur=if (f==PYROMANE) Brandweg(standort.kartenbild(),listOf(ort,start).distinct()) else null
            val t=Truppe(nummer(),s,f,start,kante=kante,brandweg=spur)
            k=k.copy(truppen=k.truppen+t)
        }
        else -> {
            val t=requireNotNull(k.truppen.singleOrNull { it.id==a.id && it.besitzer==s }) { "Wähle eine eigene Truppe." }
            if (a.vorgang==MARSCH) {
                if (marschAufLinien && a.ziel!=0) return abfangen(t,a)
                return marsch(t,a,panzerschaeden)
            }
            val b=requireNotNull(k.bauten.find { it.id==a.ziel }) { "Das Zielgebäude fehlt." }
            k.angriffssperre(t,b,runde,a.vorgang,ereignisseJeStandort)?.let { throw IllegalArgumentException(it) }
            when(a.vorgang) {
                BRAND_LEGEN -> {
                    require(a.bestaetigt) { "Bestätige die Brandstiftung." }
                    brandLegen(t,b)
                }
                ZERSTOEREN -> {
                    require(a.bestaetigt) { "Bestätige die Zerstörung ohne Belagerungsgewinn." }
                    zerstoere(listOf(b))
                    angriffsbericht(s,t.mittel,Gebaeudeangriff.ZERSTOERUNG,listOf(b))
                }
                EROBERN -> {
                    val f=requireNotNull(k.aussenfahrt(b))
                    fuhrpark(f.mittel,1,b.besitzer)
                    val alt=k.reiche.getValue(b.besitzer)
                    reich(alt.copy(offen=alt.offen-b.id),b.besitzer)
                    k=k.copy(fahrten=k.fahrten-f,erinnerungen=k.erinnerungen.filterNot { it.nach==b.id })
                    aendere(b.copy(besitzer=s,erobert=zug,goldIntegriert=false))
                    expandiere(s, eroberungen = 1)
                    angriffsbericht(s,t.mittel,Gebaeudeangriff.EROBERUNG,listOf(b))
                    if (b.typ==GOLDMINE) goldmeldung(b.id,Goldereignis.EROBERT)
                }
                BELAGERN -> {
                    k=k.copy(truppen=k.truppen-t+t.copy(belagert=b.id,rest=if(!b.modern) 1 else EckGebaeudeTyp.valueOf(b.typ.name).belagerungsRunden))
                    angriffsbericht(s,t.mittel,Gebaeudeangriff.BELAGERUNG,listOf(b))
                }
                PLUENDERN -> {
                    val w=requireNotNull(a.geben) { "Wähle die Beute." }
                    val n=b.lager.getOrDefault(w,0)
                    require(a.menge<=n) { "So viel ist nicht im Lager." }
                    ware(w,a.menge)
                    aendere(b.copy(lager=b.lager+(w to n-a.menge)))
                    angriffsbericht(s,t.mittel,Gebaeudeangriff.PLUENDERUNG,listOf(b),mapOf(w to a.menge))
                    k=k.copy(truppen=k.truppen-t+t.copy(gepluendert=runde,rest=t.rest+if(b.modern) 1 else 0))
                }
                else -> error("Unbekannter Befehl")
            }
        }
    }
}

