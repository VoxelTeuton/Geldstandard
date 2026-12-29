package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.auswertung.FlottenAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.KartenAuswertung
import de.teutonstudio.zentralbank.fachlogik.auswertung.TruppenWege
import de.teutonstudio.zentralbank.fachlogik.ereignis.KartenAenderungsGrund
import de.teutonstudio.zentralbank.fachlogik.ereignis.SpielEreignis
import de.teutonstudio.zentralbank.fachlogik.modell.AnlagenZustand
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.BauwerkZustand
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.FeldAnlage
import de.teutonstudio.zentralbank.fachlogik.modell.FrachtRichtung
import de.teutonstudio.zentralbank.fachlogik.modell.KartenEcke
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.KriegsEinheitTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Seeanschluss
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.Spielabschnitt
import de.teutonstudio.zentralbank.fachlogik.regelwerk.SpielRegelwerk

internal enum class SpielKartenWerkzeug(
    val beschriftung: String,
    val ziel: KartenZielModus,
    val startBauteil: BauteilTyp? = null,
    val startKriegsEinheit: KriegsEinheitTyp? = null,
) {
    HAUPTBAHNHOF("Hauptbahnhof", KartenZielModus.ECKE, BauteilTyp.HAUPTBAHNHOF),
    BAHNHOF("Bahnhof", KartenZielModus.ECKE, BauteilTyp.BAHNHOF),
    HAFEN("Hafen", KartenZielModus.ECKE, BauteilTyp.HAFEN),
    FRACHTER_BAUEN("Frachter bauen", KartenZielModus.ECKE),
    FRACHTSCHIFF("Frachtschiff", KartenZielModus.ECKE, BauteilTyp.FRACHTSCHIFF),
    AUFWERTEN("Aufwerten", KartenZielModus.ECKE),
    ECKE_BELAGERN("Belagern", KartenZielModus.ECKE),
    ECKE_ZERSTOEREN("Zerstören", KartenZielModus.ECKE),
    ECKE_REPARIEREN("Reparieren", KartenZielModus.ECKE),
    ECKE_ENTFERNEN("Entfernen", KartenZielModus.ECKE),
    SCHIENE("Handelslinie", KartenZielModus.KANTE, BauteilTyp.EISENBAHNLINIE),
    PANZER_BAUEN(
        "Panzer bauen",
        KartenZielModus.KANTE,
        startKriegsEinheit = KriegsEinheitTyp.PANZER,
    ),
    KRIEGSSCHIFF_BAUEN(
        "Kriegsschiff bauen",
        KartenZielModus.KANTE,
        startKriegsEinheit = KriegsEinheitTyp.KRIEGSSCHIFF,
    ),
    TRUPPE_BEWEGEN("Truppe bewegen", KartenZielModus.KANTE),
    TRUPPE_ENTFERNEN("Truppe entfernen", KartenZielModus.KANTE),
    KANTE_ZERSTOEREN("Zerstören", KartenZielModus.KANTE),
    KANTE_REPARIEREN("Reparieren", KartenZielModus.KANTE),
    KANTE_ENTFERNEN("Entfernen", KartenZielModus.KANTE),
    GESCHAEFTSBANK("Geschäftsbank", KartenZielModus.FELD, BauteilTyp.GESCHAEFTSBANK),
    VIEHHOF("Viehhof", KartenZielModus.FELD, BauteilTyp.VIEHHOF),
    ANGLER("Fischer", KartenZielModus.FELD, BauteilTyp.ANGLER),
    METZGER("Metzgerei", KartenZielModus.FELD, BauteilTyp.METZGER),
    ACKERBAU("Ackerbau", KartenZielModus.FELD, BauteilTyp.ACKERBAU),
    WINDMUEHLE("Windmühle", KartenZielModus.FELD, BauteilTyp.WINDMUEHLE),
    BRAUEREI("Brauerei", KartenZielModus.FELD, BauteilTyp.BRAUEREI),
    SYNTHETIK_KOHLEWERK("Synthetik-Kohlewerk", KartenZielModus.FELD, BauteilTyp.SYNTHETIK_KOHLEWERK),
    BAECKER("Bäckerei", KartenZielModus.FELD, BauteilTyp.BAECKER),
    ZIEGELBRENNER(
        "Ziegelwerk",
        KartenZielModus.FELD,
        BauteilTyp.ZIEGELBRENNER,
    ),
    LEHMINE("Lehmmine", KartenZielModus.FELD, BauteilTyp.LEHMINE),
    FOERSTER("Förster", KartenZielModus.FELD, BauteilTyp.FOERSTER),
    SCHREINER("Schreiner", KartenZielModus.FELD, BauteilTyp.SCHREINER),
    BOHRTURM("Bohrturm", KartenZielModus.FELD, BauteilTyp.BOHRTURM),
    RAFFINERIE("Raffinerie", KartenZielModus.FELD, BauteilTyp.RAFFINERIE),
    SYNTHETIK_RAFFINERIE(
        "Synthetik-Raffinerie",
        KartenZielModus.FELD,
        BauteilTyp.SYNTHETIK_RAFFINERIE,
    ),
    KOHLEMINE("Kohlemine", KartenZielModus.FELD, BauteilTyp.KOHLEMINE),
    STAHLFABRIK("Stahlwerk", KartenZielModus.FELD, BauteilTyp.STAHLFABRIK),
    EISENMINE("Eisenmine", KartenZielModus.FELD, BauteilTyp.EISENMINE),
    GOLDMINE("Goldmine", KartenZielModus.FELD, BauteilTyp.GOLDMINE),
    LAGER("Lager", KartenZielModus.FELD, BauteilTyp.LAGER),
    FELD_ZERSTOEREN("Zerstören", KartenZielModus.FELD),
    FELD_REAKTIVIEREN("Reaktivieren", KartenZielModus.FELD),
    FELD_ENTFERNEN("Entfernen", KartenZielModus.FELD),
}

private val planbareWerkzeuge: List<SpielKartenWerkzeug> =
    SpielKartenWerkzeug.entries.filter { eintrag ->
        eintrag.startBauteil != null &&
            eintrag != SpielKartenWerkzeug.HAUPTBAHNHOF
    }

internal fun planbareWerkzeugeAmOrt(ort: KartenOrt): List<SpielKartenWerkzeug> {
    val ziel = when (ort) {
        is KartenOrt.Ecke -> KartenZielModus.ECKE
        is KartenOrt.Kante -> KartenZielModus.KANTE
        is KartenOrt.Feld -> KartenZielModus.FELD
    }
    return planbareWerkzeuge.filter { it.ziel == ziel }
}

internal val planbareBauteilTypen: Set<BauteilTyp> =
    planbareWerkzeuge.mapNotNullTo(mutableSetOf(), SpielKartenWerkzeug::startBauteil)

internal fun direkteKartenAuswahlAktiv(
    spielabschnitt: Spielabschnitt,
    kompakteZentrale: Boolean,
    planungsmodus: Boolean,
    bauteilVorgewaehlt: Boolean,
    seewegWirdBearbeitet: Boolean,
    truppenWerdenBewegt: Boolean,
): Boolean =
    spielabschnitt == Spielabschnitt.RUNDE_NULL ||
        planungsmodus || !kompakteZentrale || bauteilVorgewaehlt ||
        seewegWirdBearbeitet || truppenWerdenBewegt

internal fun SpielKartenWerkzeug.erstelleEreignis(
    zustand: SpielZustand,
    ziel: KartenOrt,
    seewegStart: KartenOrt.Ecke?,
    seewegBearbeitungId: String?,
    truppenStart: KartenOrt.Kante?,
    truppenIds: List<String>,
): SpielEreignis {
    val spieler = requireNotNull(zustand.aktiverSpieler) { "Es ist kein Spieler aktiv." }
    return when (this) {
        SpielKartenWerkzeug.HAUPTBAHNHOF -> SpielEreignis.HauptbahnhofPlatziert(
            spieler,
            (ziel as KartenOrt.Ecke).position,
        )
        SpielKartenWerkzeug.BAHNHOF -> eckGebaeude(spieler, ziel, EckGebaeudeTyp.BAHNHOF)
        SpielKartenWerkzeug.HAFEN -> {
            val ort = (ziel as KartenOrt.Ecke).position
            val gleis = zustand.karte?.belegung?.kanten.orEmpty().any {
                it.zustand == BauwerkZustand.INTAKT && (it.position.anfang == ort || it.position.ende == ort)
            }
            if (!zustand.mk3 || gleis || zustand.spielabschnitt == Spielabschnitt.RUNDE_NULL)
                eckGebaeude(spieler, ziel, EckGebaeudeTyp.HAFEN)
            else hafenUeberSee(zustand, ort, seewegStart?.position)
        }
        SpielKartenWerkzeug.FRACHTER_BAUEN -> SpielEreignis.FrachtschiffGebaut(spieler, (ziel as KartenOrt.Ecke).position)
        SpielKartenWerkzeug.FRACHTSCHIFF -> {
            val hafenB = ziel as KartenOrt.Ecke
            if (zustand.mk3 && seewegBearbeitungId == null && seewegStart == null) {
                return hafenUeberSee(zustand, hafenB.position, null)
            }
            val hafenA = requireNotNull(seewegStart) { "Bitte zuerst den Starthafen wählen." }
            if (seewegBearbeitungId != null) {
                return SpielEreignis.SeewegRouteGeaendert(
                    spieler = spieler,
                    id = seewegBearbeitungId,
                    hafenA = hafenA.position,
                    hafenB = hafenB.position,
                )
            }
            if (zustand.mk3) {
                if (hafenA == hafenB) return SpielEreignis.FrachtschiffGebaut(spieler, hafenA.position)
                if (zustand.karte?.belegung?.eckenNachPosition?.get(hafenB.position) == null)
                    return hafenUeberSee(zustand, hafenB.position, hafenA.position)
                val frei = FlottenAuswertung.freieFrachter(zustand, spieler)
                val frachter = frei.firstOrNull { it.heimathafen == hafenA.position }
                    ?: frei.firstOrNull { it.heimathafen == hafenB.position }
                    ?: error("An einem der beiden Häfen wird ein freier Frachter benötigt.")
                return SpielEreignis.SeewegEingerichtet(frachter.id, spieler, hafenA.position, hafenB.position, FrachtRichtung.BEIDE)
            }
            val vorhandeneIds = zustand.karte?.belegung?.seewege.orEmpty().mapTo(mutableSetOf()) {
                it.id
            }
            val id = generateSequence(1) { nummer -> nummer + 1 }
                .map { nummer -> "frachtschiff-${spieler.wert}-$nummer" }
                .first { kandidat -> kandidat !in vorhandeneIds }
            SpielEreignis.SeewegEingerichtet(
                id = id,
                spieler = spieler,
                hafenA = hafenA.position,
                hafenB = hafenB.position,
                richtung = FrachtRichtung.BEIDE,
            )
        }
        SpielKartenWerkzeug.AUFWERTEN -> {
            val ecke = (ziel as KartenOrt.Ecke).position
            val bisher = requireNotNull(zustand.karte?.belegung?.eckenNachPosition?.get(ecke)) {
                "Auf der gewählten Ecke steht kein Gebäude."
            }
            val zu = when (bisher.typ) {
                EckGebaeudeTyp.BAHNHOF -> EckGebaeudeTyp.GROSSBAHNHOF
                EckGebaeudeTyp.HAFEN -> EckGebaeudeTyp.GROSSHAFEN
                else -> error("Dieses Gebäude kann nicht aufgewertet werden.")
            }
            SpielEreignis.EckGebaeudeAufgewertet(spieler, ecke, zu)
        }
        SpielKartenWerkzeug.ECKE_BELAGERN ->
            bauwerkZustand(spieler, ziel, BauwerkZustand.BELAGERT, KartenAenderungsGrund.BELAGERUNG)
        SpielKartenWerkzeug.ECKE_ZERSTOEREN,
        SpielKartenWerkzeug.KANTE_ZERSTOEREN ->
            bauwerkZustand(spieler, ziel, BauwerkZustand.ZERSTOERT, KartenAenderungsGrund.BELAGERUNG)
        SpielKartenWerkzeug.ECKE_REPARIEREN -> {
            val ecke = (ziel as KartenOrt.Ecke).position
            if (zustand.karte?.belegung?.eckenNachPosition?.get(ecke)?.zustand == BauwerkZustand.ZERSTOERT) {
                SpielEreignis.VerwaltungsruineRepariert(spieler, ecke)
            } else bauwerkZustand(spieler, ziel, BauwerkZustand.INTAKT, KartenAenderungsGrund.SPIELERAKTION)
        }
        SpielKartenWerkzeug.KANTE_REPARIEREN ->
            bauwerkZustand(spieler, ziel, BauwerkZustand.INTAKT, KartenAenderungsGrund.SPIELERAKTION)
        SpielKartenWerkzeug.ECKE_ENTFERNEN,
        SpielKartenWerkzeug.KANTE_ENTFERNEN,
        SpielKartenWerkzeug.FELD_ENTFERNEN -> SpielEreignis.KartenBelegungEntfernt(spieler, ziel, schienenerstattung = ziel is KartenOrt.Kante)
        SpielKartenWerkzeug.SCHIENE -> SpielEreignis.SchieneGebaut(
            spieler,
            (ziel as KartenOrt.Kante).position,
        )
        SpielKartenWerkzeug.PANZER_BAUEN,
        SpielKartenWerkzeug.KRIEGSSCHIFF_BAUEN -> {
            val typ = if (this == SpielKartenWerkzeug.PANZER_BAUEN) {
                KriegsEinheitTyp.PANZER
            } else {
                KriegsEinheitTyp.KRIEGSSCHIFF
            }
            val vorhandeneIds = zustand.karte?.belegung?.kriegseinheiten.orEmpty()
                .mapTo(mutableSetOf()) { einheit -> einheit.id }
            val namensTeil = typ.name.lowercase()
            val id = generateSequence(1) { nummer -> nummer + 1 }
                .map { nummer -> "$namensTeil-${spieler.wert}-$nummer" }
                .first { kandidat -> kandidat !in vorhandeneIds }
            SpielEreignis.KriegsEinheitGebaut(
                id = id,
                spieler = spieler,
                typ = typ,
                kante = (ziel as KartenOrt.Kante).position,
            )
        }
        SpielKartenWerkzeug.TRUPPE_BEWEGEN -> {
            val start = requireNotNull(truppenStart) { "Bitte zuerst eine Truppenkante wählen." }
            require(truppenIds.isNotEmpty()) {
                "Die zu bewegenden Truppen müssen im Hoverfenster gewählt werden."
            }
            val einheitenNachId = zustand.karte?.belegung?.kriegseinheitenNachId.orEmpty()
            val einheiten = truppenIds.map { id ->
                einheitenNachId[id] ?: error("Die gewählte Truppe $id wurde nicht gefunden.")
            }
            require(einheiten.all { einheit -> einheit.position == start.position }) {
                "Die gewählten Truppen stehen nicht mehr auf derselben Startkante."
            }
            require(einheiten.all { einheit -> einheit.besitzer == spieler }) {
                "Nur eigene Truppen dürfen bewegt werden."
            }
            TruppenWege.bewegung(zustand, spieler, truppenIds, (ziel as KartenOrt.Kante).position,
                nurKostenvorschau = true)
        }
        SpielKartenWerkzeug.TRUPPE_ENTFERNEN -> {
            val kante = (ziel as KartenOrt.Kante).position
            val einheit = zustand.karte?.belegung?.kriegseinheiten
                .orEmpty()
                .firstOrNull { belegung ->
                    belegung.position == kante && belegung.besitzer == spieler
                }
                ?: error("Auf der gewählten Kante steht keine eigene Truppe.")
            SpielEreignis.KriegsEinheitEntfernt(spieler = spieler, id = einheit.id)
        }
        SpielKartenWerkzeug.GESCHAEFTSBANK -> SpielEreignis.NeutraleAnlageErrichtet(
            spieler,
            (ziel as KartenOrt.Feld).position,
            FeldAnlage.Geschaeftsbank,
        )
        SpielKartenWerkzeug.VIEHHOF,
        SpielKartenWerkzeug.ANGLER,
        SpielKartenWerkzeug.METZGER,
        SpielKartenWerkzeug.ACKERBAU,
        SpielKartenWerkzeug.WINDMUEHLE,
        SpielKartenWerkzeug.BRAUEREI,
        SpielKartenWerkzeug.SYNTHETIK_KOHLEWERK,
        SpielKartenWerkzeug.BAECKER,
        SpielKartenWerkzeug.ZIEGELBRENNER,
        SpielKartenWerkzeug.LEHMINE,
        SpielKartenWerkzeug.GOLDMINE,
        SpielKartenWerkzeug.FOERSTER,
        SpielKartenWerkzeug.SCHREINER,
        SpielKartenWerkzeug.BOHRTURM,
        SpielKartenWerkzeug.RAFFINERIE,
        SpielKartenWerkzeug.SYNTHETIK_RAFFINERIE,
        SpielKartenWerkzeug.KOHLEMINE,
        SpielKartenWerkzeug.STAHLFABRIK,
        SpielKartenWerkzeug.LAGER,
        SpielKartenWerkzeug.EISENMINE -> SpielEreignis.NeutraleAnlageErrichtet(
            spieler,
            (ziel as KartenOrt.Feld).position,
            FeldAnlage.Wirtschaftsregion(requireNotNull(startBauteil)),
        )
        SpielKartenWerkzeug.FELD_ZERSTOEREN -> SpielEreignis.FeldAnlagenZustandGeaendert(
            spieler,
            (ziel as KartenOrt.Feld).position,
            AnlagenZustand.ZERSTOERT,
            KartenAenderungsGrund.BELAGERUNG,
        )
        SpielKartenWerkzeug.FELD_REAKTIVIEREN -> SpielEreignis.FeldAnlagenZustandGeaendert(
            spieler,
            (ziel as KartenOrt.Feld).position,
            AnlagenZustand.AKTIV,
            KartenAenderungsGrund.SPIELERAKTION,
        )
    }
}

private fun hafenUeberSee(
    zustand: SpielZustand,
    ort: KartenEcke,
    starthafen: KartenEcke?,
): SpielEreignis.EckGebaeudeGebaut {
    val spieler = requireNotNull(zustand.aktiverSpieler)
    require(KartenAuswertung.istHafenstandort(requireNotNull(zustand.karte), ort)) {
        "Eine freie Küstenecke mit je zwei zusammenhängenden Land- und Wasserfeldern wählen."
    }
    val optionen = FlottenAuswertung.freieFrachter(zustand, spieler)
        .filter { starthafen == null || it.heimathafen == starthafen }
        .distinctBy { it.heimathafen }
        .map { schiff ->
            SpielEreignis.EckGebaeudeGebaut(spieler, ort, EckGebaeudeTyp.HAFEN,
                Seeanschluss(schiff.heimathafen, schiff.id))
        }
    require(optionen.isNotEmpty()) {
        if (starthafen == null) "Für den Hafenbau über See zuerst an einem eigenen Hafen einen freien Frachter bereitstellen."
        else "Am gewählten Starthafen fehlt ein freier Frachter."
    }
    if (optionen.size == 1) return optionen.single()
    // Bei direkter Küstenwahl müssen Wasserweg und Liegeplatz zum selben Heimathafen passen.
    val probe = zustand.mitZusaetzlichenRohstoffen(fehlendeBauRohstoffe(zustand, BauteilTyp.HAFEN))
    return optionen.firstOrNull { SpielRegelwerk.wendeAn(probe, it).isSuccess } ?: optionen.first()
}

private fun eckGebaeude(
    spieler: de.teutonstudio.zentralbank.fachlogik.modell.SpielerId,
    ziel: KartenOrt,
    typ: EckGebaeudeTyp,
): SpielEreignis = SpielEreignis.EckGebaeudeGebaut(
    spieler = spieler,
    ecke = (ziel as KartenOrt.Ecke).position,
    typ = typ,
)

private fun bauwerkZustand(
    spieler: de.teutonstudio.zentralbank.fachlogik.modell.SpielerId,
    ziel: KartenOrt,
    zustand: BauwerkZustand,
    grund: KartenAenderungsGrund,
): SpielEreignis = SpielEreignis.KartenBauwerkZustandGeaendert(
    spieler = spieler,
    ort = ziel,
    zustand = zustand,
    grund = grund,
)

internal fun KartenOrt.anzeigeText(): String = when (this) {
    is KartenOrt.Ecke -> "Ecke (${position.x}, ${position.y})"
    is KartenOrt.Kante ->
        "Kante (${position.anfang.x}, ${position.anfang.y}) – " +
            "(${position.ende.x}, ${position.ende.y})"
    is KartenOrt.Feld ->
        "Feld (${position.zeile}, ${position.spalte}, ${position.haelfte.name.lowercase()})"
}
