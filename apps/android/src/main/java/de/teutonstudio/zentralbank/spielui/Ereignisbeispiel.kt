package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorfallart.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*

internal enum class Ereignisbeispiel(val art: Vorfallart, val typ: BauteilTyp, val bild: Int) {
    Waldbrand(WALDBRAND,FOERSTER,R.drawable.rohstoff_stamm),
    Flutwelle(FLUTWELLE,ANGLER,R.drawable.wirtschaftseinheit_angler),
    Forstunfall(FORSTUNFALL,FOERSTER,R.drawable.wirtschaftseinheit_foerster),
    Erdbeben(ERDBEBEN,ZIEGELBRENNER,R.drawable.wirtschaftseinheit_ziegelbrenner),
    Asteroideneinschlag(ASTEROIDENEINSCHLAG,BAECKER,R.drawable.katalog_meteoritenkrater),
    Brandstiftung(SABOTAGE,SCHREINER,R.drawable.katalog_pyromane),
    Eckenbrand(SABOTAGE,STAHLFABRIK,R.drawable.katalog_pyromane),
    Werksunfall(WERKSUNFALL,STAHLFABRIK,R.drawable.wirtschaftseinheit_stahlfabrik),
    Minenunglueck(MINENUNGLUECK,EISENMINE,R.drawable.wirtschaftseinheit_eisenmine);

    val beideZeitalter get() = when (art) {
        WALDBRAND, FLUTWELLE, FORSTUNFALL, ERDBEBEN, ASTEROIDENEINSCHLAG -> true
        SABOTAGE, WERKSUNFALL, MINENUNGLUECK -> false
    }

    fun modern(startPrimitiv: Boolean) = if (beideZeitalter) !startPrimitiv else this!=Brandstiftung
}

internal val stollenminen = listOf(EISENMINE,KOHLEMINE,LEHMINE,GOLDMINE)

internal fun Ereignisbeispiel.betriebstypen(modern: Boolean): List<BauteilTyp> = when (art) {
    FORSTUNFALL -> forstunfallTypen
    MINENUNGLUECK -> stollenminen
    WERKSUNFALL -> BauteilTyp.entries.filter { it.produktionsArt!=ProduktionsArt.KEINE && it !in stollenminen }
    ERDBEBEN, FLUTWELLE, ASTEROIDENEINSCHLAG -> BauteilTyp.entries.filter {
        it.produktionsArt!=ProduktionsArt.KEINE && (modern || it !in spaeteBetriebe)
    }
    else -> emptyList()
}

/** Die Buchbeispiele nutzen dieselbe Feldzuordnung wie ein echter Spielstand. */
internal fun Ereignisbeispiel.beispiel(typ: BauteilTyp=this.typ, modern: Boolean): Pair<SpielZustand,Vorfall> {
    val id=SpielerId("Beispiel")
    val ecke=KartenEcke(0,0)
    val hex=KartenHexagon(ecke,3)
    val feld=angrenzendeFelder(ecke).first()
    val kueste=feld.kanten().first { it.anfang!=ecke && it.ende!=ecke }
    val wasser=angrenzendeFelder(kueste).single { it!=feld }
    // Im Flutbeispiel öffnet sich die gesamte Seeseite der Küstenkante zum Meer.
    fun seite(p: KartenEcke) = (kueste.ende.x-kueste.anfang.x)*(p.y-kueste.anfang.y) -
        (kueste.ende.y-kueste.anfang.y)*(p.x-kueste.anfang.x)
    val gebirge=typ.benoetigtesVorkommen?.erlaubtAuf(GelaendeTyp.EBENE,KARTEN_FORMAT_VERSION_MIT_VORKOMMEN)==false
    val welt=Spielkarte(id="buch",name="Beispielkarte",hexagon=hex,gitterringe=true,
        gelaendefelder=hex.felder().filterNot { f ->
            if (art==FLUTWELLE) f.ecken().all { seite(it)*seite(ecke)<=0 }
            else typ==ANGLER && f==wasser
        }.map { f ->
            GelaendeFeld(f,when {
                typ==FOERSTER && (f==feld || ecke !in f.ecken()) -> GelaendeTyp.WALD
                gebirge && (f==feld || ecke !in f.ecken()) -> GelaendeTyp.GEBIRGE
                f==wasser -> GelaendeTyp.WALD
                else -> GelaendeTyp.EBENE
            })
        },vorkommen=typ.benoetigtesVorkommen?.let { listOf(RohstoffVorkommen(feld,it)) }.orEmpty())
    val betrieb=Bau(2,id,typ,feld=feld,modern=modern)
    val markt=Bau(1,id,BAHNHOF,ecke=ecke,modern=modern)
    val zustand=SpielZustand(spieler=listOf(Spieler(id,"Beispiel")),karte=welt)
    val ziele=if (this==Ereignisbeispiel.Eckenbrand || this==Ereignisbeispiel.Waldbrand) {
        val nachbar=angrenzendeFelder(ecke).first { it!=feld && it.kanten().any(feld.kanten()::contains) }
        listOf(betrieb,Bau(3,id,SCHREINER,feld=nachbar,modern=modern))
    } else listOf(betrieb)
    return zustand to Vorfall(0,art,ziele,umgebung=listOf(markt))
}
