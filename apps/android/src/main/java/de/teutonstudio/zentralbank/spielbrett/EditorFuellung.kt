package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.generierung.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.Serializable

@Serializable
internal data class Malpunkt(val feld: KartenFeld, val ecke: Int = 0) {
    constructor(t: DreieckTreffer) : this(t.position.zuKartenFeld(), t.naechsteEcke)
}

@Serializable
internal data class Saat(
    val seed: String = "1",
    val profil: KartenGeneratorProfil = KartenGeneratorProfil.AUSGEWOGEN,
    val dichte: VorkommensDichte = VorkommensDichte.NORMAL,
)

@Serializable
internal enum class Fuellung(val titel: String) {
    LASSEN("Unverändert"), FELD("Feldtyp"), SEED("Seed-Generator")
}

@Serializable
internal data class Bereich(
    val art: Fuellung = Fuellung.LASSEN,
    val feld: KartenWerkzeug = KartenWerkzeug.WASSER,
    val saat: Saat = Saat(),
)

@Serializable
internal data class Rahmen(
    val form: RahmenForm = RahmenForm.RECHTECK,
    val umriss: RahmenUmriss? = null,
    val dicke: Int = 1,
    val lage: RandLage = RandLage.INNEN,
    val rand: Bereich = Bereich(Fuellung.FELD),
    val innen: Bereich = Bereich(),
    val gekoppelt: Boolean = true,
    val entfernen: Set<KartenEcke> = emptySet(),
)

internal data class RahmenErgebnis(
    val gebiet: RahmenGebiet,
    val grenzteiche: List<Spezialfeld>,
    val karte: KartenVorlage,
)

private fun KartenVorlage.radiusFuer(
    land: Map<KartenFeld, GelaendeTyp>,
    vorkommen: Collection<RohstoffVorkommen>,
): KartenHexagon = if (hexagon.kugel) hexagon else hexagon.mitMindestradiusFuer(
    (land.keys.asSequence() + vorkommen.asSequence().filter { it.art == VorkommensArt.WASSEROEL }
        .map { it.position } + listOfNotNull(ausrichtung.polFeld)).asIterable(),
)

/** Ein Strich erzeugt genau eine neue Vorlage, nicht eine pro durchquertem Dreieck. */
internal fun KartenVorlage.bemale(punkte: Collection<Malpunkt>, werkzeug: KartenWerkzeug): KartenVorlage {
    if (punkte.isEmpty()) return this
    val land = landNachPosition.toMutableMap()
    val rohstoffe = vorkommenNachPosition.toMutableMap()
    val teiche = spezialfelder.toMutableSet()
    val art = werkzeug.vorkommenOderNull()
    for ((feld, ecke) in punkte) {
        require(feld.kugel == hexagon.kugel && (!feld.kugel || hexagon.enthaelt(feld)))
        when {
            werkzeug == KartenWerkzeug.WASSER -> {
                land.remove(feld)
                teiche.removeAll { feld in it.positionen }
                rohstoffe.remove(feld)
            }
            werkzeug == KartenWerkzeug.TEICH -> {
                val mitte = feld.ecken().getOrNull(ecke) ?: continue
                val teich = Spezialfeld(SpezialfeldTyp.TEICH, mitte)
                val flaeche = teich.positionen
                if (flaeche.size != 6) continue
                teiche.removeAll { alt -> alt.positionen.any { it in flaeche } }
                teiche.add(teich)
                flaeche.forEach { land.putIfAbsent(it, GelaendeTyp.EBENE); rohstoffe.remove(it) }
            }
            werkzeug == KartenWerkzeug.SPEZIAL_ENTFERNEN -> teiche.removeAll { feld in it.positionen }
            werkzeug == KartenWerkzeug.VORKOMMEN_ENTFERNEN -> rohstoffe.remove(feld)
            art != null -> {
                if (art == VorkommensArt.WASSEROEL) {
                    if (feld in land || !hexagon.enthaelt(feld)) continue
                } else if (!art.erlaubtAuf(land[feld] ?: continue, formatVersion) ||
                    teiche.any { feld in it.positionen }) continue
                rohstoffe[feld] = art
            }
            else -> {
                val typ = requireNotNull(werkzeug.gelaendeOderNull())
                if (rohstoffe[feld]?.erlaubtAuf(typ, formatVersion) != false) land[feld] = typ
            }
        }
    }
    if (land == landNachPosition && rohstoffe == vorkommenNachPosition && teiche == spezialfelder.toSet()) return this
    val neu = rohstoffe.map { RohstoffVorkommen(it.key, it.value) }.zuSortiertenVorkommen()
    return copy(
        formatVersion = if (art == null) formatVersion else maxOf(formatVersion, KARTEN_FORMAT_VERSION_MIT_VORKOMMEN),
        hexagon = radiusFuer(land, neu),
        gelaendefelder = land.zuSortiertenGelaendefeldern(),
        spezialfelder = teiche.sortedWith(compareBy({ it.mittelpunkt.y }, { it.mittelpunkt.x })),
        vorkommen = neu,
    )
}

internal fun KartenVorlage.vorschau(rahmen: Rahmen, gebiet: RahmenGebiet): RahmenErgebnis {
    val rand = if (rahmen.rand.art == Fuellung.LASSEN) emptySet() else gebiet.rand
    val innen = if (rahmen.innen.art == Fuellung.LASSEN) emptySet() else gebiet.innen
    val aktiv = rand + innen
    val grenze = spezialfelder.filter { t -> t.positionen.count { it in aktiv } in 1..5 }
    val schutz = grenze.filterNot { it.mittelpunkt in rahmen.entfernen }.flatMap { it.positionen }.toSet()
    val aendern = aktiv - schutz
    if (aendern.isEmpty()) return RahmenErgebnis(gebiet, grenze, this)
    val land = landNachPosition.toMutableMap()
    val neu = vorkommen.filterNot { it.position in aendern }.toMutableList()
    val generatoren = mutableListOf<TeilflaechenGenerator>()
    fun fuelle(felder: Set<KartenFeld>, bereich: Bereich) {
        val frei = felder - schutz
        if (frei.isEmpty()) return
        when (bereich.art) {
            Fuellung.LASSEN -> return
            Fuellung.FELD -> {
                val typ = bereich.feld.gelaendeOderNull()
                for (f in frei) {
                    if (typ == null) land.remove(f) else {
                        land[f] = typ
                        vorkommenAn(f)?.takeIf { it.erlaubtAuf(typ, formatVersion) }
                            ?.let { neu += RohstoffVorkommen(f, it) }
                    }
                }
            }
            Fuellung.SEED -> {
                val saat = bereich.saat
                val seed = requireNotNull(saat.seed.toLongOrNull()) { "Gib einen gültigen Seed ein." }
                val generator = TeilflaechenGenerator(frei, seed, saat.profil, saat.dichte)
                land.keys.removeAll(frei)
                land.putAll(generator.gelaende())
                generatoren += generator
            }
        }
    }
    if (rahmen.gekoppelt && rahmen.rand.art == Fuellung.SEED && rahmen.innen.art == Fuellung.SEED) {
        fuelle(aktiv, rahmen.rand)
    } else {
        fuelle(rand, rahmen.rand)
        fuelle(innen, rahmen.innen)
    }
    val form = radiusFuer(land, neu).takeIf { it.radius > hexagon.radius } ?: hexagon
    for (generator in generatoren) neu += generator.vorkommen(land, form)
    return RahmenErgebnis(gebiet, grenze, copy(
        formatVersion = if (neu.isEmpty()) formatVersion else maxOf(formatVersion, KARTEN_FORMAT_VERSION_MIT_VORKOMMEN),
        hexagon = form,
        gelaendefelder = land.zuSortiertenGelaendefeldern(),
        spezialfelder = spezialfelder.filterNot { t -> t.positionen.any { it in aendern } },
        vorkommen = neu.zuSortiertenVorkommen(),
    ))
}
