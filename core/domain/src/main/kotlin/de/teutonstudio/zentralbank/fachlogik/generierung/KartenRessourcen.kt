package de.teutonstudio.zentralbank.fachlogik.generierung

import de.teutonstudio.zentralbank.fachlogik.modell.*
import kotlinx.serialization.json.Json

/** Gemeinsame, in core/domain liegende Kartenquelle für Android, Server und Simulation. */
object KartenRessourcen {
    val vorlagenDateien: List<String> = KartenKatalog.familien
        .flatMap { familie -> familie.aufloesungen.map { it.dateiname } }

    fun hatVorlage(dateiname: String): Boolean =
        dateiname in vorlagenDateien || dateiname in KartenKatalog.historischeDateien

    fun text(dateiname: String): String {
        require(hatVorlage(dateiname)) { "Unbekannte Kartenvorlage: $dateiname" }
        erweiterteKugel(dateiname)?.let { return Json.encodeToString(KartenVorlage.serializer(), it) }
        return ressourcentext(dateiname)
    }

    private fun ressourcentext(dateiname: String): String {
        val pfad = "/karten/vorlagen/$dateiname"
        return requireNotNull(KartenRessourcen::class.java.getResourceAsStream(pfad)) {
            "Kartenvorlage fehlt im gemeinsamen Domain-Ressourcenbestand: $pfad"
        }.bufferedReader().use { it.readText() }
    }

    fun vorlage(dateiname: String): KartenVorlage {
        require(hatVorlage(dateiname)) { "Unbekannte Kartenvorlage: $dateiname" }
        erweiterteKugel(dateiname)?.let { return it }
        val geladen = Json.decodeFromString<KartenVorlage>(ressourcentext(dateiname))
        if (geladen.vorkommen.isNotEmpty()) return geladen
        val seed = stabilerKartenSeed(
            buildString {
                append(geladen.id)
                append('|')
                append(geladen.name)
                geladen.gelaendefelder.forEach(::append)
                geladen.spezialfelder.forEach(::append)
            },
        )
        return KartenGenerator().verteileVorkommenNeu(geladen, seed)
    }

    // Nur die Fankarte nutzt dieselben Küsten für alle Größen. Jede Erdkugel
    // hat ein eigenes geografisches Raster in den gemeinsamen Ressourcen.
    private fun erweiterteKugel(dateiname: String): KartenVorlage? {
        val stufe = KartenKatalog.aufloesung("vorlage-" + dateiname.removeSuffix(".json")) ?: return null
        val netz = stufe.kugelnetz ?: return null
        if (netz == Kugelnetz.R30) return null
        val familie = requireNotNull(KartenKatalog.familie(stufe.vorlagenId))
        if (familie.id == "kugel") return null
        val basis = vorlage(familie.aufloesungen.single { it.kugelnetz == Kugelnetz.R30 }.dateiname)
        val kinder = netz.proFlaeche / Kugelnetz.R30.proFlaeche
        fun anfang(f: KartenFeld) = Kugelnetz.R30.index(f) * kinder
        val land = buildList(basis.landfelder.size * kinder) {
            for (feld in basis.landfelder) {
                val start = anfang(feld.position)
                repeat(kinder) { add(feld.copy(position = netz.feld(start + it))) }
            }
        }
        val vorkommen = basis.vorkommen.map { v ->
            // Lehm am gemeinsamen Eck von Acker und Wald halten. Das erste
            // Kind jeder weiteren Unterteilung berührt dieselbe Ecke.
            val ecke = if (v.art == VorkommensArt.LEHM) v.position.ecken().indexOfFirst { e ->
                val nachbarn = angrenzendeFelder(e).filterNot { it == v.position }.map { basis.landNachPosition[it] }
                GelaendeTyp.WALD in nachbarn && GelaendeTyp.EBENE in nachbarn
            } else -1
            val offset = if (ecke >= 0) ecke * (kinder / 4) else kinder - 1
            v.copy(position = netz.feld(anfang(v.position) + offset))
        }
        return basis.copy(
            id = stufe.vorlagenId, name = "${basis.name} · ${stufe.titel}",
            hexagon = KartenHexagon(radius = netz.seite, kugel = true),
            gelaendefelder = land, vorkommen = vorkommen,
        )
    }
}
