package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*

internal enum class Konfliktmotiv(val titel: String, val bild: Int) {
    BRANDSTIFTUNG("Brandstiftung",R.drawable.katalog_pyromane),
    PROVOZIERT("Provozierter Krieg",R.drawable.katalog_ritter),
    UNPROVOZIERT("Unprovozierter Krieg",R.drawable.katalog_panzer),
    UNTERLASSEN("Unterlassener Krieg",R.drawable.katalog_marktplatz),
    GRENZE("Krieg um Grenzland",R.drawable.katalog_grossmarktplatz)
}

internal val Konflikteintrag.motiv get()=when (art) {
    Konfliktart.BRANDSTIFTUNG -> Konfliktmotiv.BRANDSTIFTUNG
    Konfliktart.KRIEGSVERZICHT -> Konfliktmotiv.UNTERLASSEN
    Konfliktart.KRIEGSERKLAERUNG -> when (meldung.anlass) {
        Kriegsanlass.BRAND -> Konfliktmotiv.PROVOZIERT
        Kriegsanlass.GRENZE -> Konfliktmotiv.GRENZE
        else -> Konfliktmotiv.UNPROVOZIERT
    }
}

internal sealed class Buchseite(val titel: String, val runde: Int?, val bild: Int?) {
    class Schaden(val vorfall: Vorfall) : Buchseite(vorfall.titel(),vorfall.runde,null)

    class Kapitel(val standard: Standard, val wechsel: Wechsel?=null) : Buchseite(
        if (standard==Standard.FIAT) "Bau der Zentralbank" else "Bau des Münzprägers",wechsel?.abRunde,
        if (standard==Standard.FIAT) R.drawable.katalog_zentralbank else R.drawable.katalog_muenzpraeger)

    class Konflikt(val motiv: Konfliktmotiv, val eintrag: Konflikteintrag?=null) :
        Buchseite(motiv.titel,eintrag?.runde,motiv.bild)

    fun untertitel(z: SpielZustand): String = when (this) {
        is Schaden -> vorfall.betriebe.joinToString { it.titel() }
        is Kapitel -> standard.titel
        is Konflikt -> requireNotNull(eintrag).meldung.let { m ->
            listOf(m.von,m.an).joinToString(" und ") { id -> z.spieler.first { it.id==id }.name }
        }
    }
}

internal val kapitelbeispiele=listOf(Standard.GOLDSTANDARD,Standard.FIAT).associate {
    "beispiel-${it.name}" to Buchseite.Kapitel(it)
}
internal val konfliktbeispiele=Konfliktmotiv.entries.associate {
    "beispiel-${it.name}" to Buchseite.Konflikt(it)
}

/** Ein Kapitel beginnt vor den Zügen seiner ersten Runde. Die bisherigen Kennungen
 * der Schadensmeldungen sind unabhängig von Kapiteln und Kriegsentscheidungen. */
internal fun SpielZustand.buchverlauf(ich: SpielerId): Map<String,Buchseite> {
    val k=kapitel ?: return emptyMap()
    val schaeden=schadensverlauf(ich).mitKennungen().entries.groupBy { it.value.runde }
    val konflikte=k.reiche[ich]?.konflikte.orEmpty().groupBy { it.runde }
    val wechsel=k.wechsel.associateBy { it.abRunde }
    return buildMap {
        for (runde in (schaeden.keys+konflikte.keys+wechsel.keys).sorted()) {
            wechsel[runde]?.let { put("kapitel-${it.standard}",Buchseite.Kapitel(it.standard,it)) }
            val iterator=schaeden[runde].orEmpty().listIterator()
            fun schaden() {
                val (id,v)=iterator.next()
                put(id,Buchseite.Schaden(v))
            }
            for ((i,e) in konflikte[runde].orEmpty().withIndex()) {
                while (iterator.nextIndex()<e.vorherigeSchaeden && iterator.hasNext()) schaden()
                put("konflikt-$runde-$i",Buchseite.Konflikt(e.motiv,e))
            }
            while (iterator.hasNext()) schaden()
        }
    }
}

/** Zwei fiktive Reiche auf einer eigenen Karte, auch vor der ersten Partie verfügbar. */
internal fun Konfliktmotiv.beispiel(): Pair<SpielZustand,Kriegsmeldung> {
    val links=SpielerId("West")
    val rechts=SpielerId("Ost")
    val hex=KartenHexagon(radius=6)
    val welt=Spielkarte(id="konflikt",name="Beispielkarte",hexagon=hex,
        gelaendefelder=hex.felder().map { GelaendeFeld(it,GelaendeTyp.EBENE) })
    val start=Bau(1,links,BauteilTyp.BAHNHOF,ecke=KartenEcke(-4,0))
    val markt=Bau(2,rechts,BauteilTyp.BAHNHOF,ecke=KartenEcke(if (this==Konfliktmotiv.GRENZE) 2 else 4,0))
    val brand=this!=Konfliktmotiv.UNPROVOZIERT && this!=Konfliktmotiv.GRENZE
    val weg=(-4..2 step 2).map { KartenEcke(it,0) }
    val feld=angrenzendeFelder(KartenKante.zwischen(weg.last(),KartenEcke(4,0))).first()
    val ziel=Bau(3,rechts,BauteilTyp.SCHREINER,feld=feld)
    val bauten=if (brand) listOf(start,markt,ziel.copy(zerstoert=true,abgebrannt=true)) else listOf(start,markt)
    val k=Kapitelstand(bauten=bauten,reiche=mapOf(links to Reich(),rechts to Reich()))
    val z=SpielZustand(spieler=listOf(Spieler(links,"Westreich"),Spieler(rechts,"Ostreich")),karte=welt,kapitel=k)
    if (!brand) return z to z.kriegserklaerung(links,rechts)
    val tat=Brandort(Brandweg(start,weg),markt,ziel,listOf(ziel.id))
    return z to Kriegsmeldung(rechts,links,Kriegsanlass.BRAND,brand=tat,schaden=tat.schaden)
}
