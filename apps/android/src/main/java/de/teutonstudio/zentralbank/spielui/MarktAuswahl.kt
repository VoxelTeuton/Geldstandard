package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.*
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal enum class Marktart(val titel: String) {
    TAUSCH("Tausch"), KAUF("Kaufen"), VERKAUF("Verkaufen"), STEG("Steg"),
    HAFEN("Hafen")
}

internal fun Kapitelstand.marktarten(aussen: Boolean): List<Marktart> = when {
    standard==Standard.ROHSTOFF -> listOf(if (aussen) Marktart.STEG else Marktart.TAUSCH)
    aussen -> listOf(Marktart.HAFEN)
    else -> listOf(Marktart.KAUF,Marktart.VERKAUF)
}

internal fun Kapitelstand.marktwaren(art: Marktart): List<Rohstoff> {
    val aussen = art==Marktart.STEG || art==Marktart.HAFEN
    if (art !in marktarten(aussen)) return emptyList()
    return if (aussen) handelswaren - Rohstoff.GOLD else handelswaren
}

/** Ein Kurs kann aus mehreren Abschlüssen gemittelt sein. Erst den exakten Quotienten kürzen. */
internal fun Kurs.ganzeMengen(abgabe: Int): Pair<Int,Int>? {
    if (x.z.signum()<=0 || y.z.signum()<=0) return null
    val verhaeltnis = x / y
    if (verhaeltnis.z.bitLength()>31 || verhaeltnis.n.bitLength()>31) return null
    val basis = verhaeltnis.z.toInt() to verhaeltnis.n.toInt()
    val vielfaches = ((abgabe.toLong()+basis.first/2)/basis.first).toInt()
        .coerceIn(1,Int.MAX_VALUE / maxOf(basis.first,basis.second))
    return basis.mal(vielfaches)
}

internal fun Pair<Int,Int>.mengenAendern(links: Boolean, menge: Int, fest: Boolean): Pair<Int,Int> {
    if (menge<1) return this
    if (!fest) return if (links) menge to second else first to menge
    val basis = tauschverhaeltnis(first,second)
    val schritt = if (links) basis.first else basis.second
    val anzahl = ((menge.toLong()+schritt/2)/schritt).coerceAtLeast(1).toInt()
    return basis.mal(anzahl) ?: this
}

internal data class Tauschwahl(val geben: Rohstoff, val nehmen: Rohstoff) {
    fun waehle(w: Rohstoff, abgabe: Boolean) = when {
        abgabe && w==nehmen || !abgabe && w==geben -> Tauschwahl(nehmen,geben)
        abgabe -> copy(geben=w)
        else -> copy(nehmen=w)
    }

    fun angebot(x: Int, y: Int, an: SpielerId?) =
        Auftrag(ANGEBOT,geben=geben,nehmen=nehmen,menge=x,gegenmenge=y,partner=an)

    fun stegauftrag(ort: Int, pakete: Int) = Auftrag(STEGTAUSCH,ort,geben=geben,nehmen=nehmen,menge=pakete)
}

internal fun Kapitelstand.paket(wahl: Tauschwahl, pakete: Int): Pair<Int,Int>? = try {
    stegpaket(wahl.geben,wahl.nehmen,pakete)
} catch (_: ArithmeticException) {
    null
}

internal fun Pair<Int,Int>.mal(pakete: Int): Pair<Int,Int>? = try {
    Math.multiplyExact(first,pakete) to Math.multiplyExact(second,pakete)
} catch (_: ArithmeticException) {
    null
}

internal fun Bruch.kurz() = if (n == java.math.BigInteger.ONE) z.toString() else toString()

@Composable
internal fun WarenBild(w: Rohstoff) {
    Image(rememberSpielIcon(w.rohstoffIconPfad(),34.dp), w.titel(), Modifier.size(34.dp))
}

// Zwischen zwei Frames können mehrere Klicks eintreffen. Erst beim Klick lesen.
internal fun mengenschritt(menge: ()->Int, maximum: Int, erhoehen: Boolean, setze: (Int)->Unit) {
    val jetzt=menge()
    if (erhoehen) {
        if (jetzt<maximum) setze(jetzt+1)
    } else if (jetzt>1) setze(jetzt-1)
}

@Composable
internal fun MarktMenge(titel: String, ware: Rohstoff?, menge: ()->Int, tag: String, maximum: Int=Int.MAX_VALUE, setze: (Int)->Unit) {
    val n=menge()
    Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(4.dp)) {
        if (ware!=null) WarenBild(ware)
        Column(Modifier.weight(1f)) {
            Text(titel,style=MaterialTheme.typography.labelLarge)
            if (ware!=null) Text(ware.titel(),style=MaterialTheme.typography.titleMedium)
        }
        val name = ware?.titel() ?: titel
        OutlinedIconButton({ mengenschritt(menge,maximum,false,setze) }, Modifier.testTag("$tag-minus").semantics {
            contentDescription = "$titel · $name verringern"
        }, enabled=n>1) { Text("−",style=MaterialTheme.typography.titleLarge) }
        Text(n.toString(),Modifier.widthIn(min=32.dp).testTag("$tag-menge"),textAlign=TextAlign.Center,
            style=MaterialTheme.typography.titleLarge)
        OutlinedIconButton({ mengenschritt(menge,maximum,true,setze) },Modifier.testTag("$tag-plus").semantics {
            contentDescription = "$titel · $name erhöhen"
        }, enabled=n<maximum) { Text("+",style=MaterialTheme.typography.titleLarge) }
    }
}

@Composable
internal fun MarktPaar(von: Rohstoff?, x: String, an: Rohstoff?, y: String) {
    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        if (von!=null) WarenBild(von) else Symbol(Zeichen.Finanzen)
        Text(x,style=MaterialTheme.typography.titleMedium)
        Symbol(Zeichen.Pfeil)
        if (an!=null) WarenBild(an) else Symbol(Zeichen.Finanzen)
        Text(y,style=MaterialTheme.typography.titleMedium)
    }
}

@Composable
internal fun Gebot.Leistungen(k: Kapitelstand) {
    angebot.Leistungen(k)
}

@Composable
internal fun Auftrag.Leistungen(k: Kapitelstand) {
    val a = this
    MarktPaar(a.geben, if (a.geben==null) a.betrag.anzeige(k) else a.menge.toString(),
        a.nehmen, if (a.nehmen==null) a.betrag.anzeige(k) else a.gegenmenge.toString())
}

// Auch null ist ein fertiges Ergebnis (kein Fehler bzw. kein Botangebot).
internal class MarktErgebnis<T>(val wert: T)

@Composable
internal fun <T> marktBerechnung(vararg schluessel: Any?, berechnen: ()->T): MarktErgebnis<T>? {
    // Ein alter Auftrag darf während der nächsten Prüfung niemals die Buchung freigeben.
    val ergebnis=remember(*schluessel) { mutableStateOf<MarktErgebnis<T>?>(null) }
    LaunchedEffect(ergebnis) {
        ergebnis.value=withContext(Dispatchers.Default) { MarktErgebnis(berechnen()) }
    }
    return ergebnis.value
}

internal fun SpielZustand.marktFehler(a: Auftrag, vorrat: Map<Rohstoff,Int>?=null): String? {
    val problem = runCatching {
        if (vorrat!=null && a.vorgang==ANGEBOT && a.antwortAuf==null && a.unterschrift.isEmpty()) {
            requireNotNull(kapitel).pruefeMarktangebot(a,spieler.first { it.id==aktiverSpieler },vorrat::getValue)
        } else KapitelRegeln.schritt(this,auftrag(a))
    }.exceptionOrNull() ?: return null
    return when (problem) {
        is Rohstoffmangel -> if (a.vorgang==ANNEHMEN || a.vorgang==DIREKTTAUSCH) "Eine Seite hat zu wenig ${problem.ware.titel()}."
            else "${problem.ware.titel()} · ${problem.verfuegbar} von ${problem.bedarf} verplanbar."
        is ArithmeticException -> "Die Menge ist zu groß."
        else -> problem.message?.takeUnless { it.startsWith("Failed requirement") }
            ?: "Prüfe Vorräte und Handelszugang."
    }
}
