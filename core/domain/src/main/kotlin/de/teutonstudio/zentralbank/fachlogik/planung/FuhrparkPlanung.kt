package de.teutonstudio.zentralbank.fachlogik.planung

import de.teutonstudio.zentralbank.fachlogik.auswertung.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.regelwerk.ProzugRegelwerk

/** Nur abgelegene Produktionsanlagen. Lager und Banken folgen ihren eigenen Anschlussregeln. */
internal fun SpielZustand.lkwZiele(): List<LkwZiel> {
    val k = karte ?: return emptyList()
    if (!zonenwirtschaftAktiv) return emptyList()
    val gebunden = lagerwirtschaft?.eroberteFeldanlagen.orEmpty().mapTo(hashSetOf()) { it.feld }
    val einzug = if (k.gitterringe) emptySet() else k.belegung.ecken.flatMapTo(hashSetOf()) {
        KartenAuswertung.einzugsEntfernungen(k, it.position, k.radiusFuer(it.typ)).keys
    }
    return k.belegung.felder.mapNotNull { feld ->
        val typ = (feld.anlage as? FeldAnlage.Wirtschaftsregion)?.bauteil ?: return@mapNotNull null
        val ziel = feld.position
        if (typ.produktionsArt == ProduktionsArt.KEINE || feld.zustand == AnlagenZustand.ZERSTOERT ||
            ziel in gebunden || k.istTeichfeld(ziel) || ziel in einzug ||
            k.gitterringe && k.belegung.ecken.any { it.position.ring(ziel) <= k.radiusFuer(it.typ) }) null
        else LkwZiel(ziel, typ)
    }
}

private fun SpielZustand.mitEcken(ecken: List<EckBelegung>): SpielZustand {
    val k = requireNotNull(karte)
    return if (ecken == k.belegung.ecken) this else copy(karte = k.copy(belegung = k.belegung.copy(ecken = ecken)))
}

/** Nach Ausbau des Netzes oder Zerstörung eines Ziels steht der Wagen wieder frei. */
internal fun SpielZustand.ohneUngueltigeFahrten(): SpielZustand {
    val ecken = karte?.belegung?.ecken ?: return this
    if (ecken.none { it.fuhrpark.fahrten.isNotEmpty() }) return this
    val ziele = lkwZiele().mapTo(hashSetOf()) { it.feld }
    return mitEcken(ecken.map { e ->
        e.copy(fuhrpark = e.fuhrpark.copy(fahrten = e.fuhrpark.fahrten.filter { it.ziel in ziele }))
    })
}

/** Neuberechnung nur der Produktion und Fixkosten. Ölabholungen, Lagerüberträge
 * und fällige Zahlungen sind bereits zu Zugbeginn gebucht. */
internal fun SpielZustand.mitFuhrpark(plaene: List<Standortplan>, unversorgt: Set<KartenEcke>): SpielZustand {
    if (plaene.isEmpty()) return this
    val k = requireNotNull(karte)
    val zug = requireNotNull(zugStatus)
    val p = zug.prozug
    val jeOrt = plaene.associateBy { it.ort }
    val offen = p.verwaltungsVerpflichtungen.filter { it.id !in p.versorgteStandorte }.map { it.id.ecke }
    require(jeOrt.size == plaene.size && offen.containsAll(jeOrt.keys)) { "Ungültiger Standort im Fuhrpark." }
    val erlaubt by lazy { lkwZiele().mapTo(hashSetOf()) { it.feld } }
    val land by lazy { lkwLand(k.gelaendefelder, k.spezialfelder) }
    val ecken = k.belegung.ecken.map { e ->
        val plan = jeOrt[e.position] ?: return@map e
        require(e.besitzer == zug.spieler && e.zustand == BauwerkZustand.INTAKT)
        val alt = e.fuhrpark
        val fahrten = if (plan.ziele == alt.fahrten.map { it.ziel }) alt.fahrten else {
            require(plan.ziele.all { it in erlaubt }) { "Ein Lkw braucht einen Betrieb außerhalb der Einzugsgebiete." }
            val kosten = lkwKosten(land, e.position, plan.ziele)
            plan.ziele.map { LkwFahrt(it, requireNotNull(kosten[it]) { "Kein durchgehender Landweg zum Betrieb." }) }
        }
        require(e.position !in unversorgt || fahrten.size <= alt.lastkraftwagen) {
            "Zum Bau eines Lkw muss der Standort versorgt werden."
        }
        e.copy(fuhrpark = Fuhrpark(if (plan.abFolgezug) alt.antrieb else plan.antrieb,
            maxOf(alt.lastkraftwagen, fahrten.size), fahrten))
    }
    val ziele = ecken.filter { it.besitzer == zug.spieler }.flatMap { it.fuhrpark.fahrten }.map { it.ziel }
    require(ziele.distinct().size == ziele.size) { "Dieser Betrieb hat bereits einen Lkw." }
    val neu = mitEcken(ecken)
    if (neu === this) return this
    val zonen = ZonenAuswertung.ermittle(neu, zug.spieler).filter { it.standort.position in offen }
    val buchungen = mutableListOf<ProduktionsBuchung>()
    val pflichten = zonen.associate { zone ->
        val e = zone.standort
        val ort = e.position
        val anzahl = e.fuhrpark.lastkraftwagen - k.belegung.eckenNachPosition.getValue(ort).fuhrpark.lastkraftwagen
        val bedarf = e.bedarf()
        val brutto = if (lagerwirtschaft == null) zone.bruttoErtrag else {
            val (bestand, laeufe) = ZonenAuswertung.eigenproduktion(zone, true, bedarf)
            buchungen += laeufe
            bestand
        }
        // Der Fahrzeugkauf löst keine zusätzliche automatische Stahlproduktion aus.
        val kosten = if (anzahl == 0) bedarf else bedarf + (Rohstoff.STAHL to anzahl * Fuhrpark.STAHL_PRO_LKW)
        ort to ProzugRegelwerk.versorgungsverpflichtung(VerwaltungsVerpflichtungId(zug.zugId, ort),
            e.typ, kosten, brutto).copy(fuhrpark = e.fuhrpark, neueLkw = anzahl)
    }
    return neu.copy(zugStatus = zug.copy(prozug = p.copy(
        verwaltungsVerpflichtungen = p.verwaltungsVerpflichtungen.map { pflichten[it.id.ecke] ?: it },
        produktionsBuchungen = buchungen,
        zonenAbbauertraege = zonen.flatMap { zone ->
            zone.abbau.map { (feld, mengen) -> ZonenAbbauertrag(feld, zone.standort.position, mengen) }
        },
    )))
}

internal fun SpielZustand.mitFolgeantrieb(spieler: SpielerId, plaene: List<Standortplan>): SpielZustand {
    if (plaene.none { it.abFolgezug }) return this
    return mitEcken(requireNotNull(karte).belegung.ecken.map { e ->
        val plan = plaene.firstOrNull { it.ort == e.position && it.abFolgezug }
        if (plan == null || e.besitzer != spieler) e else e.copy(fuhrpark = e.fuhrpark.copy(antrieb = plan.antrieb))
    })
}
