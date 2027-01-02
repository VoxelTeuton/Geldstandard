package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen

private fun SpielZustand.nameVon(id: SpielerId) = spieler.first { it.id==id }.name

private const val Handelsregeln = "Ihr seht beide Reiche unter „Ertragsringe“. Wirtschaftsdaten bleiben privat. " +
    "An beiden Enden einer Handelslinie spart ihr einmal je Standort 25 % des Goldwerts der Fixkosten, aufgerundet auf ganze Waren. " +
    "Fehlen Preise, spart ihr einen Baumstamm, an modernen Standorten eine Kohle. " +
    "Ritter können die Linie verlängern. Weitere Standorte geben den Rabatt nicht weiter."

internal fun SpielZustand.diplomatietasten(
    ich: SpielerId, an: SpielerId, handel: () -> Unit, waehlen: (Auftrag) -> Unit,
): List<Ringtaste> = buildList {
    val k = requireNotNull(kapitel)
    if (ich==an || an !in k.reiche || ich !in k.reiche) return@buildList
    val optionen = k.vertragsoptionen(ich, an)
    fun taste(titel: String, art: Vorgang) {
        add(Ringtaste(titel, Zeichen.Schild) { waehlen(Auftrag(art,partner=an)) })
    }
    if (k.feinde(ich,an)) {
        if (k.allianzkrieg(ich,an)) add(Ringtaste("Allianzkrieg · kein Frieden",Zeichen.Schild,aktiv=false) {})
        else if (optionen.any { it.vorgang==FRIEDENSANGEBOT }) taste("Friedensvertrag aushandeln", FRIEDENSANGEBOT)
        else add(Ringtaste("Friedensangebot offen",Zeichen.Blatt,aktiv=false) {})
        return@buildList
    }
    if (!k.verbuendet(ich,an)) taste("Krieg erklären", KRIEG)
    if (k.beistand(ich,an)) taste("Verteidigungsbündnis beenden", BUENDNIS_ENDE)
    if (k.handelspartner(ich,an)) {
        add(Ringtaste("Handelsbündnis beenden",Zeichen.Handel) { waehlen(Auftrag(HANDELSBUENDNIS_ENDE,partner=an)) })
    } else if (k.gegner(ich).isEmpty()) {
        val angebot=optionen.firstOrNull { it.vorgang==HANDELSBUENDNIS }
        if (angebot!=null) add(Ringtaste("Handelsbündnis anbieten",Zeichen.Handel) { waehlen(angebot) })
        else add(Ringtaste("Handelsbündnis angefragt",Zeichen.Handel,aktiv=false) {})
    }
    if (k.gegner(ich).isEmpty()) {
        if (optionen.any { it.vorgang==SCHUTZBUENDNIS }) taste("Verteidigungsbündnis anbieten", SCHUTZBUENDNIS)
        else if (!k.verbuendet(ich,an)) add(Ringtaste("Verteidigungsbündnis angefragt",Zeichen.Schild,aktiv=false) {})
        add(Ringtaste("Handel anbieten", Zeichen.Handel, klick=handel))
    } else {
        for (auftrag in optionen.filter { it.vorgang==KRIEGSBEITRITT }) {
            val name=nameVon(requireNotNull(auftrag.gegen))
            add(Ringtaste("Kriegsbeitritt gegen $name anbieten", Zeichen.Spieler) { waehlen(auftrag) })
        }
        for (offen in k.vertraege.filter { it.von==ich && it.an==an && it.art==KRIEGSBEITRITT }) {
            val name=nameVon(requireNotNull(offen.gegen))
            add(Ringtaste("Beitritt gegen $name angefragt", Zeichen.Spieler, aktiv=false) {})
        }
        if (isEmpty()) add(Ringtaste("Verbündet",Zeichen.Schild,aktiv=false) {})
    }
}

@Composable
internal fun Diplomatiering(
    anker: Offset, rand: PaddingValues, z: SpielZustand, ich: SpielerId, reiche: List<SpielerId>, ort: KartenOrt?,
    schliessen: () -> Unit, handel: (SpielerId) -> Unit, senden: (Auftrag) -> Unit,
    angreifen: (Angriff) -> Unit,
) {
    var partner by remember(reiche) { mutableStateOf(reiche.singleOrNull()) }
    val an = partner
    if (an==null) {
        Ortsring(anker,rand,"Reich wählen",reiche.map { id ->
            Ringtaste(z.nameVon(id),Zeichen.Spieler) { partner=id }
        },Zeichen.Schliessen,schliessen)
        return
    }
    var auftrag by remember(an) { mutableStateOf<Auftrag?>(null) }
    val gebaeude = ort?.let { z.kapitel?.treffer(an,it) }
    val angriffe = remember(z,gebaeude) { gebaeude?.let { z.angriffe(it) }.orEmpty() }
    val tasten = buildList {
        for (angriff in angriffe) add(Ringtaste(angriff.titel,
            if (angriff.art==ZERSTOEREN) Zeichen.Abriss else Zeichen.Schild) { angreifen(angriff) })
        addAll(z.diplomatietasten(ich,an,{ handel(an) }) { auftrag=it })
    }
    Ortsring(anker,rand,z.nameVon(an),tasten,Zeichen.Schliessen,schliessen,gebaeude)
    auftrag?.let { a ->
        val k = requireNotNull(z.kapitel)
        val name = z.nameVon(an)
        if (a.vorgang==KRIEG) {
            Kriegserklaerung(z,z.kriegserklaerung(ich,an),{ auftrag=null }) {
                schliessen()
                senden(a)
            }
            return@let
        }
        if (a.vorgang==FRIEDENSANGEBOT && k.standard!=Standard.FIAT) {
            Friedensangebot(z,ich,an,{ auftrag=null }) { rate ->
                schliessen()
                senden(a.copy(goldauflage=rate))
            }
            return@let
        }
        val frage = when (a.vorgang) {
            HANDELSBUENDNIS -> "Willst du $name ein Handelsbündnis anbieten? $Handelsregeln"
            HANDELSBUENDNIS_ENDE -> "Handelsbündnis mit $name beenden? Eure gemeinsamen Linien, die Ersparnis und die gemeinsame Reichskarte entfallen."
            SCHUTZBUENDNIS -> "Willst du $name ein Verteidigungsbündnis anbieten? Wenn euch jemand angreift, leistet ihr euch gegenseitig Beistand."
            BUENDNIS_ENDE -> "Willst du das Verteidigungsbündnis mit $name beenden?"
            KRIEGSBEITRITT -> "Soll $name an deiner Seite gegen ${z.nameVon(requireNotNull(a.gegen))} kämpfen?"
            else -> "Willst du $name Frieden anbieten? Stimmt das Reich zu, enden euer Krieg und eure gegenseitigen Belagerungen."
        }
        AlertDialog(onDismissRequest={ auftrag=null }, title={ Text(name) }, text={ Text(frage,Modifier.verticalScroll(rememberScrollState())) },
            confirmButton={ Button({ schliessen(); senden(a) }) {
                Text(when(a.vorgang) {
                    BUENDNIS_ENDE -> "Bündnis beenden"
                    HANDELSBUENDNIS_ENDE -> "Handelsbündnis beenden"
                    else -> "Angebot senden"
                })
            } }, dismissButton={ Nebentaste("Abbrechen") { auftrag=null } })
    }
}

@Composable
internal fun Vertragsdialog(z: SpielZustand, v: Vertragsangebot, senden: (Auftrag) -> Unit) {
    val name = z.nameVon(v.von)
    val frage = when (v.art) {
        HANDELSBUENDNIS -> "$name bietet dir ein Handelsbündnis an. $Handelsregeln"
        SCHUTZBUENDNIS -> "$name bietet dir ein Verteidigungsbündnis an. Bei einem Angriff leistet ihr euch automatisch Beistand."
        KRIEGSBEITRITT -> "$name bittet dich, dem Krieg gegen ${z.nameVon(requireNotNull(v.gegen))} beizutreten."
        else -> {
            val rate=v.goldauflage
            val angebot=if (rate!=null && rate.zahler==v.an && rate.waren.isNotEmpty())
                "$name fordert für den Frieden einen Warenkorb je Runde von dir."
            else "$name bietet dir Frieden an."
            "$angebot Euer Krieg und eure gegenseitigen Belagerungen enden bei Annahme."
        }
    }
    BrettBeiEreignisPausieren()
    AlertDialog(onDismissRequest={},title={ Text("Angebot von $name") },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(frage)
            if (v.art==KRIEGSBEITRITT) Kriegsszene(z,Kriegsmeldung(v.an,requireNotNull(v.gegen),Kriegsanlass.BEITRITT,v.von))
            v.goldauflage?.let { Vertragslast(z,it,if (it.zahler==v.von) v.an else v.von) }
        }
    },
        confirmButton={ Button({ senden(v.antwort(true)) }) { Text("Annehmen") } },
        dismissButton={ Nebentaste("Ablehnen") { senden(v.antwort(false)) } })
}
