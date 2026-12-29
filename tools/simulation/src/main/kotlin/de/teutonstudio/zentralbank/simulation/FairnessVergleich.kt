package de.teutonstudio.zentralbank.simulation

import de.teutonstudio.zentralbank.anwendung.BotKoordinator
import de.teutonstudio.zentralbank.anwendung.SpielSitzung
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.auswertung.ring
import de.teutonstudio.zentralbank.fachlogik.engine.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.start.erstelleSchnellspiel
import java.io.File
import java.util.concurrent.Executors

private class Messung(private val engine: SpielEngine = StandardSpielEngine(automatischenProzugBeginnen = false)) :
    SpielEngine by engine {
    var neubauten = 0
    var angriff = 0
    var erobert = 0
    var punkte = 0
    var zusatz = 0
    var extra = 0
    var natur = 0

    override fun anwenden(zustand: SpielZustand, aktion: SpielAktion): Result<SpielSchrittErgebnis> {
        val schritt = engine.anwenden(zustand, aktion)
        if (schritt.isFailure || aktion !is SpielAktion.Kapitel || zustand.spielabschnitt != Spielabschnitt.REGULAER)
            return schritt
        when (aktion.auftrag.vorgang) {
            Vorgang.BAU -> neubauten++
            Vorgang.BRAND_LEGEN, Vorgang.PLUENDERN, Vorgang.ZERSTOEREN, Vorgang.BELAGERN -> angriff++
            Vorgang.EROBERN -> { angriff++; erobert++ }
            Vorgang.ENDE -> {
                val id = aktion.spieler
                val k = zustand.kapitel!!
                val r = zustand.rundenzähler
                val welt = zustand.karte!!
                val nach = schritt.getOrThrow().zustand.kapitel!!
                fun naturereignisse(stand: Kapitelstand) = stand.reiche[id]?.vorfaelle.orEmpty().count {
                    it.runde == r && !it.art.ausfall && it.art != Vorfallart.SABOTAGE
                }
                natur += naturereignisse(nach)
                punkte = k.reiche.getValue(id).expansion.punkte
                if (k.expansionsrisiko(id) > 0) {
                    val gefahr = if (k.standard == Standard.ROHSTOFF) k.naturgefahr(welt,id,r,emptyMap())
                        else k.industrierisiko(welt,id,r)
                    if (gefahr > 0) zusatz = k.expansionsrisiko(id)
                    // Derselbe Zug aus demselben Stand ohne Zuschlag. Der Vergleich bleibt außerhalb der Sitzung.
                    if (natur > 0) {
                        val ohne = zustand.copy(kapitel=k.copy(fairnessModus=false))
                        val normal = engine.anwenden(ohne,aktion).getOrThrow().zustand.kapitel!!
                        extra += (natur - naturereignisse(normal)).coerceAtLeast(0)
                    }
                }
            }
            else -> Unit
        }
        return schritt
    }

    fun zeile(): String {
        val werte = "$neubauten;$angriff;$erobert;$punkte;$zusatz;$natur;$extra"
        neubauten=0; angriff=0; erobert=0; punkte=0; zusatz=0; natur=0; extra=0
        return werte
    }
}

/** Nur im zweiten Versuch. Der aggressive Bot spart bis zu fünf Züge und baut
 * danach mit seinen eigenen Vorräten. Jeder Auftrag geht durch die reguläre Engine. */
private class Bauoffensive {
    var spart = true

    // Nur im Belastungstest. Bei komplett vollem Netz kann der normale Bot
    // manchmal keine Waren mehr freigeben. Dann eine Mehrproduktion pausieren.
    fun lagerEntlasten(sitzung: SpielSitzung, bots: BotKoordinator): Boolean {
        val z = sitzung.zustand
        val id = z.aktiverSpieler!!
        val waren = z.kapitelZugplan().ueberschuesse.values.flatMap { it.keys }.toSet()
        if (waren.isEmpty()) return false
        for (bau in z.kapitel!!.von(id).asReversed()) {
            if (bau.imBau || bau.zerstoert || bau.pausiert || bau.typ.ertrag.keys.none { it in waren }) continue
            val pause = z.auftrag(Auftrag(Vorgang.PAUSE,bau.id))
            val ende = z.auftrag(Auftrag(Vorgang.ENDE))
            if (sitzung.aktionenAtomarAnwenden(listOf(pause,ende)).isSuccess) {
                bots.pause(false)
                println("Lager entlastet ${z.karte!!.id} Fairness=${z.kapitel!!.fairnessModus} Runde=${z.rundenzähler+1}")
                return true
            }
        }
        return false
    }

    fun zugBeendet(sitzung: SpielSitzung): Boolean {
        val z = sitzung.zustand
        val id = z.aktiverSpieler!!
        if (z.spielabschnitt != Spielabschnitt.REGULAER || z.rundenzähler >= 15 ||
            z.spieler.first { it.id==id }.botProfil != BotProfil.AGGRESSIV || z.kapitel!!.standard != Standard.ROHSTOFF)
            return false
        if (spart && z.rundenzähler < 5 && sitzung.aktionAnwenden(z.auftrag(Auftrag(Vorgang.ENDE))).isSuccess)
            return true
        spart = false
        val welt = z.karte!!
        val markt = z.kapitel!!.von(id).first { it.ecke != null }
        val ecke = markt.ecke!!
        val felder = (benachbarteEcken(ecke)+ecke).flatMap(::angrenzendeFelder).distinct()
            .filter { ecke.ring(it)<=markt.radius }.sortedBy { ecke.ring(it) }
        val ziele = listOf(FOERSTER,SCHREINER,LEHMINE,ZIEGELBRENNER,VIEHHOF,METZGER,ACKERBAU,WINDMUEHLE,BAECKER,BRAUEREI)
        for (typ in ziele) {
            val stand = sitzung.zustand
            val k = stand.kapitel!!
            val eigene = k.von(id)
            if (eigene.any { it.zerstoert }) break
            if (eigene.count { it.typ == typ } >= (if (typ in gruendung) 2 else 1)) continue
            if (holzbau.any { (w,n) -> eigene.sumOf { it.bestand(w) } < n }) break
            val frei = k.belegteBaufelder(id)
            val feld = felder.firstOrNull { it !in frei && welt.geeignet(typ,it) } ?: continue
            sitzung.aktionAnwenden(stand.auftrag(Auftrag(Vorgang.BAU,feld=feld,bau=typ)))
        }
        return false
    }
}

private fun partie(start: SpielZustand, seed: Long, modus: Boolean, runden: Int, ziel: StringBuilder, offensive: Boolean) {
    val messung = Messung()
    val sitzung = SpielSitzung(start.copy(kapitel=start.kapitel!!.copy(fairnessModus=modus)),engine=messung)
    val bots = BotKoordinator(sitzung)
    val bau = if (offensive) Bauoffensive() else null
    val lauf = mutableMapOf<SpielerId,String>()
    while (sitzung.zustand.rundenzähler < runden && sitzung.zustand.ergebnis == null) {
        val vor = sitzung.zustand
        check(bau?.zugBeendet(sitzung) == true || bots.schritt() || bau?.lagerEntlasten(sitzung,bots) == true) {
            "Seed $seed Runde ${vor.rundenzähler+1}: ${sitzung.botFortschritt.meldung}"
        }
        val z = sitzung.zustand
        lauf[vor.aktiverSpieler!!] = messung.zeile()
        if (vor.rundenzähler == z.rundenzähler && z.ergebnis == null) continue
        val k = z.kapitel!!
        for ((platz,spieler) in start.spieler.withIndex()) {
            val bauten = k.von(spieler.id).filterNot { it.imBau || it.zerstoert }
            val betriebe = bauten.filter { it.typ.produktionsArt != ProduktionsArt.KEINE && !it.pausiert && !it.werksausfall }
            val zug = lauf[spieler.id] ?: "0;0;0;0;0;0;0"
            val sieg = if (z.ergebnis?.gewinner == spieler.id) 1 else 0
            ziel.appendLine("$seed;${start.karte!!.name};${if (modus) 1 else 0};${vor.rundenzähler+1};$platz;${spieler.botProfil};${k.standard};${betriebe.size};${bauten.size};$zug;$sieg")
        }
        lauf.clear()
    }
}

/** Pro Seed genau dieselbe Karte, Zugfolge und Profilverteilung in beiden Varianten. */
fun main(args: Array<String>) {
    val (anzahl,runden,threads) = args.take(3).map { it.toInt() }
    val ausgabe = File(args[3]).apply { mkdirs() }
    val seeds = generateSequence(1L) { it+1 }.filter { SeedZufallsquelle(it).naechsteGanzzahl(5)==0 }.take(anzahl)
    val pool = Executors.newFixedThreadPool(threads)
    val jobs = seeds.map { seed ->
        pool.submit {
            val datei = File(ausgabe,"$seed.csv")
            if ("--fortsetzen" in args && datei.isFile) return@submit
            val basis = erstelleSchnellspiel(seed)
            val start = basis.copy(spieler=basis.spieler.map { it.copy(steuerung=SpielerSteuerung.BOT) })
            check(start.spieler.map { it.botProfil }.toSet() == BotProfil.entries.toSet())
            val csv = StringBuilder("seed;karte;fair;runde;platz;profil;standard;betriebe;bauten;neubau;angriff;erobert;punkte;zuschlag;natur;extra;sieg\n")
            for (aktiv in listOf(false,true)) partie(start,seed,aktiv,runden,csv,"--offensive" in args)
            datei.writeText(csv.toString())
            println("OK $seed")
        }
    }.toList()
    pool.shutdown()
    var fehler = 0
    jobs.forEach { runCatching { it.get() }.onFailure { e -> e.printStackTrace(); fehler++ } }
    check(fehler == 0) { "$fehler unvollständige Paare" }
}
