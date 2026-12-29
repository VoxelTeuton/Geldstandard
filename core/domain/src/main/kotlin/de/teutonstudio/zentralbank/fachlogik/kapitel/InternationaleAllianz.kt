package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.ALLIANZANTWORT
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerSteuerung

fun Kapitelstand.allianzGegen(angreifer: SpielerId): Set<SpielerId> =
    kriege.filter { it.international && it.a == angreifer }.mapTo(mutableSetOf()) { it.b }

fun Kapitelstand.allianzkrieg(x: SpielerId, y: SpielerId) =
    x != y && kriege.any { it.international && it.beteiligt(x) && it.beteiligt(y) }

fun Kapitelstand.verbuendet(x: SpielerId, y: SpielerId) =
    x != y && !feinde(x,y) && (beistand(x, y) || kriege.any { it.international && it.b == x && y in allianzGegen(it.a) })

/** Jedes Mitglied kämpft für sich. Nur die Niederlage des Angreifers beendet alle Fronten. */
internal fun Buchung.hauptbahnhofBesiegt(sieger: SpielerId, besiegt: SpielerId) {
    if (!k.allianzkrieg(sieger, besiegt)) return
    val angreiferVerlor = sieger in k.allianzGegen(besiegt)
    val mitgliedVerlor = besiegt in k.allianzGegen(sieger)
    val angreifer = if (angreiferVerlor) besiegt else sieger
    berichte(Kriegsereignis.Diplomatie(runde,sieger,besiegt,Kriegsverlauf.HAUPTBAHNHOF),
        k.allianzGegen(angreifer)+angreifer)
    kriegeSetzen(k.kriege.filterNot { krieg ->
        krieg.international && (angreiferVerlor && krieg.a == besiegt || krieg.a == sieger && krieg.b == besiegt)
    })
    if (angreiferVerlor) aufrufeBeenden(besiegt)
    if (mitgliedVerlor && k.allianzGegen(sieger).isEmpty()) aufrufeBeenden(sieger)
    fun name(id: SpielerId) = z.spieler.first { it.id == id }.name
    meldung(when {
        angreiferVerlor -> "Die Allianz hat die Belagerung am Hauptbahnhof von ${name(besiegt)} gewonnen. Der Allianzkrieg ist beendet."
        k.allianzGegen(sieger).isEmpty() -> "${name(besiegt)} war das letzte Mitglied der Allianz gegen ${name(sieger)}. Der Krieg ist beendet."
        else -> "${name(besiegt)} wurde aus dem Krieg gegen ${name(sieger)} gedrängt. Die übrigen Mitglieder kämpfen weiter."
    })
}

internal fun Buchung.aufrufeBeenden(angreifer: SpielerId) {
    k = k.copy(reiche = k.reiche.mapValues { (_, r) ->
        r.copy(aufrufe = r.aufrufe.filterNot { it.angreifer == angreifer })
    })
}

internal fun Buchung.kriegeSetzen(kriege: List<Krieg>) {
    beendeHandelsbuendnisse(k.handelsbuendnisse.filterTo(mutableSetOf()) { paar ->
        kriege.any { it.beteiligt(paar.erster) && it.beteiligt(paar.zweiter) }
    })
    k = k.copy(kriege = kriege, reiche=k.reiche.mapValues { (id,r) ->
        fun imKrieg(p: SpielerId) = kriege.any { !it.international && it.beteiligt(id) && it.beteiligt(p) }
        r.copy(kriegsmeldungen=r.kriegsmeldungen.filter { imKrieg(it.von) },
            friedensversuche=r.friedensversuche.filterKeys(::imKrieg))
    }, lieferungen = k.lieferungen.filterNot { v ->
        kriege.any { it.beteiligt(v.auflage.zahler) && it.beteiligt(v.empfaenger) }
    }, schutzbuendnisse = k.schutzbuendnisse.filterNotTo(mutableSetOf()) { paar ->
        kriege.any { it.beteiligt(paar.erster) && it.beteiligt(paar.zweiter) }
    }).ohneUeberholteAngebote()
    k = k.copy(truppen = k.truppen.map { t ->
        if (t.belagert != null && !k.feinde(t.besitzer, k.bau(t.belagert).besitzer))
            t.copy(belagert = null, rest = 0)
        else t
    })
}

private fun Buchung.beitreten(angreifer: SpielerId, mitglied: SpielerId) {
    val partner = k.allianzGegen(angreifer)
    berichte(Kriegsereignis.Diplomatie(runde,mitglied,angreifer,Kriegsverlauf.ALLIANZBEITRITT),
        partner+angreifer)
    // Eigenständige Kriege gegen den Angreifer gehen in der Allianz auf.
    // Ein weiterer Beitritt darf einen laufenden Allianzkrieg nicht auflösen.
    val andere = k.kriege.filterNot { krieg ->
        !krieg.international && krieg.beteiligt(mitglied) && (krieg.beteiligt(angreifer) || partner.any(krieg::beteiligt))
    }
    kriegeSetzen(andere + Krieg(angreifer, mitglied, international = true))
}

internal fun Buchung.internationaleReaktion(angreifer: SpielerId, opfer: SpielerId) {
    val aufruf = Allianzaufruf(angreifer, opfer)
    for (p in z.spieler) {
        val r = k.reiche[p.id] ?: continue
        when {
            p.id == angreifer -> reich(r.copy(verdraengt = r.verdraengt + opfer), p.id)
            p.id in k.allianzGegen(angreifer) -> continue
            p.steuerung == SpielerSteuerung.BOT -> beitreten(angreifer, p.id)
            r.aufrufe.none { it.angreifer == angreifer } -> reich(r.copy(aufrufe = r.aufrufe + aufruf), p.id)
        }
    }
}

// Das ausgeschiedene Reich identifiziert diesen Aufruf auch bei mehreren Vorfällen eindeutig.
fun Allianzaufruf.antwort(beitritt: Boolean) = Auftrag(ALLIANZANTWORT, partner = opfer, bestaetigt = beitritt)

internal fun Buchung.allianzantwort(wer: SpielerId, a: Auftrag): SpielZustand {
    val r = requireNotNull(k.reiche[wer])
    val aufruf = requireNotNull(r.aufrufe.singleOrNull { it.opfer == a.partner }) {
        "Dieser Allianzaufruf ist nicht mehr offen."
    }
    require(a == aufruf.antwort(a.bestaetigt) && aufruf.angreifer in k.reiche && aufruf.angreifer != wer &&
        z.spieler.single { it.id == wer }.steuerung == SpielerSteuerung.MENSCH)
    reich(r.copy(aufrufe = r.aufrufe - aufruf), wer)
    if (a.bestaetigt) beitreten(aufruf.angreifer, wer)
    return z.copy(kapitel = k)
}
