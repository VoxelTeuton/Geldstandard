package de.teutonstudio.zentralbank.fachlogik.kapitel

import de.teutonstudio.zentralbank.fachlogik.auswertung.gitterAbstand
import de.teutonstudio.zentralbank.fachlogik.auswertung.MilitaerAuswertung
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.MARSCH
import de.teutonstudio.zentralbank.fachlogik.modell.*
import java.util.PriorityQueue

private fun Kapitelstand.gegnerischeEcken(wer: SpielerId) =
    truppen.filter { it.mittel!=Fahrzeug.KRIEGSSCHIFF && feinde(wer,it.besitzer) }.mapTo(hashSetOf()) { it.ecke }

/** Die gewählte Figur bleibt bei einem Sieg zuerst erhalten. */
fun Kapitelstand.rittergruppe(t: Truppe): List<Int> = if (t.mittel!=Fahrzeug.RITTER) emptyList() else
    listOf(t.id) + truppen.filter {
        it.id!=t.id && it.mittel==Fahrzeug.RITTER && it.besitzer==t.besitzer && it.ecke==t.ecke
    }.map { it.id }.sorted()

val Auftrag.marschbedarf get() = Math.multiplyExact(via.size+1,ritter.size.coerceAtLeast(1))

fun SpielZustand.marschbedarf(t: Truppe, a: Auftrag): Int =
    Marschwege(requireNotNull(karte),requireNotNull(kapitel),t.mittel,t.besitzer).bedarf(t,a)

/** Bei einem Kantenziel muss der letzte Schritt genau über die angetippte Kante führen.
 * Bei gleichen Kosten ist die Route unabhängig von der Reihenfolge der Kartendaten. */
fun SpielZustand.marschauftrag(truppe: Truppe, ziel: KartenOrt): Auftrag {
    val welt = requireNotNull(karte)
    val start = truppe.ecke
    val see = truppe.mittel==Fahrzeug.KRIEGSSCHIFF
    val k = requireNotNull(kapitel)
    val netz=Marschwege(welt,k,truppe.mittel,truppe.besitzer)
    val starts = if (see) requireNotNull(truppe.kante).let { setOf(it.anfang,it.ende) } else setOf(start)
    val schiffe = if (see) k.truppen.filter { it.mittel==Fahrzeug.KRIEGSSCHIFF }.mapNotNull { it.kante }.toSet() else emptySet()
    val kante = (ziel as? KartenOrt.Kante)?.position
    val enden = when (ziel) {
        is KartenOrt.Ecke -> setOf(ziel.position)
        is KartenOrt.Kante -> {
            if (see) require(welt.istBefahrbar(KriegsEinheitTyp.KRIEGSSCHIFF,ziel.position) &&
                ziel.position!=truppe.kante) { "Wähle eine andere Seekante." }
            else require(netz.begehbar(ziel.position)) { "Hier fehlt eine Schienenbrücke oder ein Segelbootpfad." }
            setOf(ziel.position.anfang,ziel.position.ende)
        }
        is KartenOrt.Feld -> {
            if (see) require(ziel.position !in welt.landNachPosition && welt.enthaeltFeld(ziel.position)) { "Wähle ein Wasserfeld." }
            else require(ziel.position in welt.landNachPosition) { "Auf dem Wasser ist kein Marsch möglich." }
            ziel.position.ecken().toSet()-starts
        }
    }
    require(kante!=null || enden.none { it in starts }) { "Die Truppe steht schon hier." }
    val gegner = if (see) emptySet() else k.gegnerischeEcken(truppe.besitzer)
    // Mit kostenlosen Kanten kann der Gitterabstand die Kosten überschätzen.
    // Dann zuerst nach Bedarf, bei Gleichstand nach tatsächlicher Strecke suchen.
    class Schritt(val ort: KartenEcke, val kosten: Int, val laenge: Int, val vorher: Schritt?) {
        // Auf der Kugel wird die Entfernungstabelle für die erste Ecke gespeichert.
        // Die Ziele bleiben für alle Schritte gleich, die Zwischenorte wechseln.
        val rest = if (netz.mitFreifahrt) 0L else enden.minOf { it.gitterAbstand(ort) }
        val schaetzung = kosten + rest
    }
    val offen=PriorityQueue(compareBy<Schritt>({ it.schaetzung },{ if (netz.mitFreifahrt) it.laenge.toLong() else it.rest },{ it.ort }))
    val beste=starts.associateWith { Schritt(it,0,0,null) }.toMutableMap()
    offen.addAll(beste.values)
    while (offen.isNotEmpty()) {
        val s = offen.remove()
        if (s!==beste[s.ort]) continue
        if (s.ort in enden && (kante==null && truppe.mittel!=Fahrzeug.PYROMANE || s.ort !in gegner)) {
            val ankunft=when {
                kante==null -> s.ort
                s.ort==kante.anfang -> kante.ende
                else -> kante.anfang
            }
            val letzter=if (kante==null) s.vorher else s
            val weg=generateSequence(letzter) { it.vorher }.map { it.ort }.toList().asReversed()
            val via=weg.drop(1)
            require(via.size<=128) { "Der Weg ist zu lang. Wähle ein näher gelegenes Ziel." }
            return Auftrag(MARSCH,truppe.id,ecke=ankunft,via=via,ritter=k.rittergruppe(truppe),
                seestart=if (see) weg.first() else null)
        }
        // Ein Kampf beendet den Marsch. Freie Umwege bleiben möglich.
        if (s.ort in gegner) continue
        if (s.laenge>=129) continue
        val nachbarn = if (see) welt.seenachbarn(s.ort) else benachbarteEcken(s.ort)
        for (n in nachbarn) {
            val abschnitt=KartenKante.zwischen(s.ort,n)
            if (if (see) abschnitt in schiffe else !netz.begehbar(abschnitt)) continue
            val kosten=s.kosten+netz.kosten(abschnitt)
            val alt=beste[n]
            if (alt!=null && (kosten>alt.kosten || kosten==alt.kosten && s.laenge+1>=alt.laenge)) continue
            val weiter=Schritt(n,kosten,s.laenge+1,s)
            beste[n]=weiter
            offen.add(weiter)
        }
    }
    throw IllegalArgumentException(if (see) "Kein durchgehender Seeweg zum Ziel." else "Kein durchgehender Landweg zum Ziel.")
}

private fun Buchung.seefahrt(t: Truppe, a: Auftrag) {
    val start = requireNotNull(t.kante)
    val von = a.seestart ?: t.ecke
    require(a.ritter.isEmpty() && (von==start.anfang || von==start.ende))
    val weg = listOf(von)+a.via+requireNotNull(a.ecke)
    require(weg.distinct().size==weg.size)
    require(weg.zipWithNext().all { (x,y) -> y in benachbarteEcken(x) }) { "Nur benachbarte Seekanten sind befahrbar." }
    val kanten = weg.zipWithNext(KartenKante::zwischen)
    require(kanten.all { welt.istBefahrbar(KriegsEinheitTyp.KRIEGSSCHIFF,it) }) { "Nur Seekanten sind befahrbar." }
    val ziel = kanten.last()
    val schiffe = k.truppen.filter { it.mittel==Fahrzeug.KRIEGSSCHIFF && it.kante in kanten }
    require(schiffe.all { it.kante==ziel && k.feinde(s,it.besitzer) }) { "Eine Seekante ist belegt." }
    verplane(mapOf(t.marschkosten to kanten.size))
    // Eine Seekante trägt genau ein Schiff. Bei 1 gegen 1 fallen beide.
    val uebrig = k.truppen-t-schiffe.toSet()
    k=k.copy(truppen=if (schiffe.isEmpty()) uebrig+t.copy(ecke=weg.last(),kante=ziel) else uebrig)
    if (schiffe.isNotEmpty()) gefechtsbericht(listOf(t),schiffe,weg.last())
}

/** Auch über WLAN und beim Laden die einzelnen Kanten prüfen und den gesamten Weg einmal buchen. */
internal fun Buchung.marsch(t: Truppe, a: Auftrag, panzerschaeden: Boolean) {
    if (t.mittel==Fahrzeug.KRIEGSSCHIFF) return seefahrt(t,a)
    require(a.seestart==null)
    val ziel = requireNotNull(a.ecke)
    val vorOrt=marschAufLinien && a.ziel>0 && ziel==t.ecke && a.via.isEmpty()
    val weg = if (vorOrt) listOf(ziel) else listOf(t.ecke)+a.via+ziel
    require(weg.distinct().size==weg.size) { "Der Marsch enthält einen Umweg zur selben Ecke." }
    val gegner = k.gegnerischeEcken(s)
    require(a.via.none { it in gegner }) { "Ein Kampf beendet den Marsch." }
    val netz=marschwege(t)
    for ((von,nach) in weg.zipWithNext()) {
        require(nach in benachbarteEcken(von) && netz.begehbar(KartenKante.zwischen(von,nach))) {
            "Der Weg muss zusammenhängen. Ritter überqueren Wasser nur auf Schienenbrücken oder Segelbootpfaden."
        }
    }
    val letzte=if (vorOrt) t.kante else KartenKante.zwischen(weg[weg.lastIndex-1],ziel)
    if (a.ritter.isNotEmpty()) {
        val mitglieder = k.rittergruppe(t).toSet()
        require(a.ritter.first()==t.id && a.ritter.size<=mitglieder.size &&
            a.ritter.distinct().size==a.ritter.size && mitglieder.containsAll(a.ritter)) {
            "Nur eigene Ritter derselben Ecke können gemeinsam marschieren."
        }
        if (!vorOrt) verplane(mapOf(t.marschkosten to a.marschbedarf))
        if (!vorOrt) trenneHandelsbruecken(a.ritter.toSet())
        rittermarsch(a.ritter,ziel,letzte)
        return
    }
    val bedarf=netz.bedarf(t,a)
    if (bedarf>0) verplane(mapOf(t.marschkosten to bedarf))
    val feind=k.truppen.firstOrNull { it.mittel!=Fahrzeug.KRIEGSSCHIFF && it.ecke==ziel && k.feinde(s,it.besitzer) }
    require(t.mittel!=Fahrzeug.PYROMANE || feind==null) { "Pyromanen können keine Truppen angreifen." }
    if (t.mittel==Fahrzeug.RITTER || feind!=null) {
        val betroffen=k.handelsbruecken.values.filter { (ritter) ->
            ritter.id==t.id || ritter.ecke==ziel && k.feinde(s,ritter.besitzer)
        }
        trenneHandelsbruecken(betroffen.mapTo(mutableSetOf()) { it.ritter.id })
    }
    val verloren=feind?.mittel==Fahrzeug.PANZER && t.mittel==Fahrzeug.RITTER
    k=k.copy(truppen=if (verloren) k.truppen-t else k.truppen.filterNot { it==feind || it==t }+
        t.copy(ecke=ziel,belagert=null,rest=0,kante=letzte,
            brandweg=t.brandweg?.let { it.copy(pfad=it.pfad+weg.drop(1)) }))
    if (feind!=null) gefechtsbericht(listOf(t),listOf(feind),ziel)
    if (panzerschaeden && t.mittel==Fahrzeug.PANZER && k.kriege.any { it.beteiligt(s) }) {
        // Nur tatsächlich verlegte Schienen schützen. Jede freie Kante hat genau zwei Nachbarfelder.
        val gleise = k.schienen()
        val felder = mutableSetOf<KartenFeld>()
        for ((von,nach) in weg.zipWithNext()) {
            val kante = KartenKante.zwischen(von,nach)
            if (kante !in gleise) felder.addAll(angrenzendeFelder(kante))
        }
        // Die Truppenliste enthält bereits das Kampfergebnis an der Zielecke.
        val ziele=k.bauten.filter { it.feld in felder && !it.zerstoert && k.feinde(s,it.besitzer) &&
            (!ritterschutz || k.ritterwache(it).isEmpty()) }
        zerstoere(ziele)
        angriffsbericht(s,t.mittel,Gebaeudeangriff.ZERSTOERUNG,ziele)
    }
}

private fun Buchung.rittermarsch(ids: List<Int>, ziel: KartenEcke, letzte: KartenKante?) {
    val truppen = k.truppen.associateBy { it.id }
    val feinde = k.truppen.filter { it.mittel!=Fahrzeug.KRIEGSSCHIFF && it.ecke==ziel && k.feinde(s,it.besitzer) }
    trenneHandelsbruecken(feinde.mapTo(mutableSetOf()) { it.id })
    val wache = feinde.filter { it.mittel==Fahrzeug.RITTER }.sortedBy { it.id }
    val (uebrig,verluste) = when {
        feinde.any { it.mittel==Fahrzeug.PANZER } -> 0 to emptyList()
        wache.isEmpty() -> ids.size to feinde
        else -> {
            val kampf = MilitaerAuswertung.kampfvorschau(ids.size,wache.size)
            kampf.angreifer.uebrig to if (kampf.angreifer.uebrig>0) feinde else wache.drop(kampf.verteidiger.uebrig)
        }
    }
    val weg = ids.toMutableSet().apply { addAll(verluste.map { it.id }) }
    val ankunft = ids.take(uebrig).map { truppen.getValue(it).copy(ecke=ziel,kante=letzte) }
    k=k.copy(truppen=k.truppen.filterNot { it.id in weg }+ankunft)
    if (feinde.isNotEmpty()) gefechtsbericht(ids.map(truppen::getValue),feinde,ziel)
}

/** Ruinen bleiben auf dem Feld. Weder der Betrieb noch seine Vorräte wechseln den Besitzer. */
internal fun Buchung.zerstoere(ziele: List<Bau>, bericht: String? = null, art: Vorfallart?=null) {
    if (ziele.isEmpty()) return
    val ids = ziele.mapTo(hashSetOf()) { it.id }
    val brand = art==Vorfallart.WALDBRAND || art==Vorfallart.SABOTAGE
    k = k.copy(bauten=k.bauten.map { if (it.id in ids) it.copy(zerstoert=true,abgebrannt=brand,
        krater=art==Vorfallart.ASTEROIDENEINSCHLAG,werksausfall=false) else it })
    if (bericht!=null) meldung(bericht)
    else for (b in ziele) meldung("${b.name} № ${b.id} zerstört. Kein Belagerungsgewinn.")
}
