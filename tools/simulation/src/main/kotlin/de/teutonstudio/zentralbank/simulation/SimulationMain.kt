package de.teutonstudio.zentralbank.simulation

import java.nio.file.Files
import java.nio.file.Path
import kotlinx.serialization.encodeToString

fun main(args: Array<String>) {
    if (args.firstOrNull() in listOf("--goldstandard","--kapitel-duell")) {
        val runden=args.getOrNull(1)?.toInt() ?: 120
        val seeds=args.drop(2).map { it.toLong() }.ifEmpty { listOf(1L,2L,3L,4L,5L,42L) }
        val dauer=seeds.mapNotNull { seed ->
            val schaeden=Schadensstatistik()
            val spiel=kapitelSimulation(seed,runden,statistik=schaeden,duell=args.first()=="--kapitel-duell") {}
            val wechsel=spiel.kapitel!!.wechsel
            val gold=wechsel.firstOrNull()?.abRunde
            val fiat=wechsel.getOrNull(1)?.abRunde
            val n=if (gold!=null && fiat!=null) fiat-gold else null
            println("Seed=$seed Gold=$gold Fiat=$fiat Dauer=$n Ende=${spiel.rundenzähler} Sieg=${spiel.ergebnis!=null} $schaeden")
            n
        }.sorted()
        if (dauer.isNotEmpty()) println("Fiat ${dauer.size}/${seeds.size} · Median ${(dauer[(dauer.size-1)/2]+dauer[dauer.size/2])/2.0} · ${dauer.first()} bis ${dauer.last()}")
        return
    }
    if(args.firstOrNull() in listOf("--kapitel","--kapitel-bank")) {
        require(args.size in 1..3) { "Aufruf mit --kapitel oder --kapitel-bank [Seed] [Runden]" }
        kapitelSimulation(args.getOrNull(1)?.toLong() ?: 42L, args.getOrNull(2)?.toInt() ?: 120, banktest=args.first()=="--kapitel-bank")
        return
    }
    val argumente = SimulationsArgumente.lesen(args)
    val ergebnis = SimulationsLaeufer().ausfuehren(
        SimulationsKonfiguration(
            spiele = argumente.spiele,
            seed = argumente.seed,
            maximaleEntscheidungen = argumente.maximaleEntscheidungen,
            agenten = argumente.agenten,
            szenarioId = argumente.karte,
            parallelitaet = argumente.parallelitaet,
        ),
    )
    Files.createDirectories(argumente.ausgabeOrdner)
    val episodenDatei = argumente.expliziteJsonl
        ?: argumente.ausgabeOrdner.resolve("episoden.jsonl")
    EpisodenJsonl.exportieren(episodenDatei, ergebnis.episoden.asSequence())
    val statistikDatei = argumente.ausgabeOrdner.resolve("statistik.json")
    Files.writeString(statistikDatei, EpisodenJsonl.json.encodeToString(ergebnis.statistik))
    println(
        "Simulation: ${ergebnis.statistik.beendet}/${ergebnis.statistik.spiele} beendet, " +
            "${ergebnis.statistik.truncations} trunciert, " +
            "${ergebnis.statistik.fehler.size} Fehler",
    )
    println("Episoden: ${episodenDatei.toAbsolutePath()}")
    println("Statistik: ${statistikDatei.toAbsolutePath()}")
    check(ergebnis.statistik.fehler.isEmpty()) {
        ergebnis.statistik.fehler.joinToString("; ")
    }
}

private data class SimulationsArgumente(
    val spiele: Int = 1,
    val seed: Long = 0L,
    val maximaleEntscheidungen: Int = 500,
    val agenten: List<String> = listOf("zufall"),
    val karte: String = "kleine-wirtschaft-v1",
    val ausgabeOrdner: Path = Path.of("build", "simulationen"),
    val expliziteJsonl: Path? = null,
    val parallelitaet: Int = 1,
) {
    companion object {
        fun lesen(args: Array<String>): SimulationsArgumente {
            var wert = SimulationsArgumente()
            var index = 0
            while (index < args.size) {
                val schluessel = args[index]
                val argument = args.getOrNull(index + 1)
                    ?: error("Wert nach $schluessel fehlt.")
                wert = when (schluessel) {
                    "--spiele", "--episodes" -> wert.copy(spiele = argument.toInt())
                    "--seed" -> wert.copy(seed = argument.toLong())
                    "--max-entscheidungen", "--max-steps" ->
                        wert.copy(maximaleEntscheidungen = argument.toInt())
                    "--spieler" -> wert.copy(
                        agenten = argument.split(',').map(String::trim).filter(String::isNotEmpty),
                    )
                    "--karte" -> wert.copy(karte = argument)
                    "--ausgabe" -> wert.copy(ausgabeOrdner = Path.of(argument), expliziteJsonl = null)
                    "--output" -> {
                        val datei = Path.of(argument)
                        wert.copy(
                            ausgabeOrdner = datei.parent ?: Path.of("."),
                            expliziteJsonl = datei,
                        )
                    }
                    "--parallel" -> wert.copy(parallelitaet = argument.toInt())
                    else -> error("Unbekanntes Argument: $schluessel")
                }
                index += 2
            }
            return wert
        }
    }
}
