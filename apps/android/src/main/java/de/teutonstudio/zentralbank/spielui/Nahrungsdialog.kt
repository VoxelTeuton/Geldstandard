package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext

internal fun KapitelZugplan.nahrungsluecken() =
    engpaesse.filter { it.ware==NAHRUNG && it.kosten>it.ertrag }.sortedBy { it.runden }

private val Versorgungsluecke.dringend get() = runden<=3

// Bei einer Verbesserung von drei auf vier Runden bleibt der erste Hinweis bestätigt.
internal fun Versorgungsluecke.warnstufen(prefix: String): List<String> {
    val netz = prefix+standorte.sorted().joinToString(",")
    return if (dringend) listOf(netz,"$netz:dringend") else listOf(netz)
}

/** Nur noch unverplante Zutaten aus dem betroffenen Netz empfehlen. */
internal fun Kapitelstand.nahrungstipps(plan: KapitelZugplan, luecke: Versorgungsluecke): List<String> = buildList {
    val ort = bau(luecke.standorte.first())
    val netz = netz(ort)
    val lokal = plan.lagerNachPlan.filter { zugang(it)?.id in netz && !it.zerstoert }
    fun menge(w: Rohstoff) = lokal.sumOf { it.bestand(w) } +
        netz.sumOf { plan.ueberschuesse[it]?.get(w) ?: 0 }
    fun verarbeiten(typ: BauteilTyp, zutat: Rohstoff) {
        val rezept = typ.rezepte.first { zutat in it.verbrauch }
        val n = rezept.verbrauch.getValue(zutat)
        if (menge(zutat)<n || !betriebFreigegeben(typ)) return
        val betriebe = lokal.filter { it.typ==typ }
        val frei = betriebe.firstOrNull { laufzahl(it)>plan.rezepte[it.id].orEmpty().size }
        val rat = when {
            frei?.pausiert==true -> "Starte ${frei.titel()} wieder."
            frei!=null -> "Plane unter „Verarbeitung“ einen weiteren Lauf bei ${frei.titel()}."
            typ==BRAUEREI -> "Baue eine weitere Brauerei."
            else -> "Baue einen weiteren ${typ.bezeichnung()}."
        }
        add("$rat Aus $n ${zutat.titel()} erhältst du ${rezept.ertrag.getValue(NAHRUNG)} Nahrung.")
    }
    verarbeiten(METZGER,FISCH)
    verarbeiten(METZGER,FLEISCH)
    verarbeiten(BAECKER,MEHL)
    verarbeiten(BRAUEREI,GETREIDE)
    if (menge(WOLLE)>=3) {
        val fischer = lokal.firstOrNull { it.typ==ANGLER }
        val aktion = if (fischer==null) "Baue einen Fischer an einer Küste oder einem Teich"
            else "Nutze ${fischer.titel()}"
        add("${menge(WOLLE)} Wolle sind übrig. $aktion und verarbeite den Fisch beim Metzger zu Nahrung.")
    }
    if (isEmpty()) add("Lege einen Acker im inneren Ring an und verarbeite je 2 Getreide in der Brauerei zu 1 Nahrung.")
    val hafen = lokal.firstOrNull { it.hafen && it.modern && it.versorgt && !blockiert(it) }
    if (hafen!=null) add("Importiere über ${hafen.titel()} mindestens ${luecke.kosten-luecke.ertrag} Nahrung pro Runde.")
    else add("Biete einem Mitspieler überschüssige Waren im Tausch gegen Nahrung an.")
}

@Composable
internal fun Nahrungsdialog(z: SpielZustand, plan: KapitelZugplan, luecken: List<Versorgungsluecke>,
                            schliessen: ()->Unit, zugplan: ()->Unit) {
    val k = requireNotNull(z.kapitel)
    val dringend = luecken.first().dringend
    Krisendialog("nahrungswarnung",if (dringend) "Deine Nahrungsreserven verringern sich"
        else "Du verbrauchst mehr Nahrung, als du erzeugst",schliessen,aktionen={
        Button({ schliessen(); zugplan() }) { Text("Zugplan öffnen") }
    }) {
        if (dringend) Vorfallszene(z,null,listOf(k.bau(luecken.first().standorte.first())))
        for (l in luecken) {
            Text(l.standorte.joinToString(" · ") { k.bau(it).titel() },style=MaterialTheme.typography.titleMedium)
            Spieltext("Bedarf ${l.kosten} · Ertrag ${l.ertrag} · Fehlmenge ${l.kosten-l.ertrag} Nahrung pro Runde")
            Spieltext("Vorrat am Zugende · ${l.lager} Nahrung")
            Spieltext(l.reichweite(z.rundenzähler+1))
            if (l.standorte.any { plan.versorgung[it]==false })
                Text("Die Versorgung fällt bereits in diesem Zug aus. Prüfe auch die übrigen Betriebskosten.",
                    color=MaterialTheme.colorScheme.error)
            Text("Das kannst du tun",style=MaterialTheme.typography.titleSmall)
            for (tipp in remember(k,plan,l) { k.nahrungstipps(plan,l) }) Spieltext("• $tipp")
        }
    }
}
