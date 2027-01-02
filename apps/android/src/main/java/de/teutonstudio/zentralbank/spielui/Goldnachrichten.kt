package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.spielbrett.foerderdauer
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.KartenOrt
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.Nebentaste
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen
import de.teutonstudio.zentralbank.spielbrett.kapitelfarbe

internal fun Goldmeldung.kennung() = "$runde-$grube-$art-${spieler.wert}"

internal fun Kapitelstand.gemeldeteGruben(meldungen: List<Goldmeldung>) = meldungen.map { m ->
    m.anschluss?.grube ?: bauten.find { it.id==m.grube && it.typ==BauteilTyp.GOLDMINE && it.feld!=null }
        ?: Bau(m.grube,m.spieler,BauteilTyp.GOLDMINE,feld=m.feld)
}.distinctBy { it.id }

@Composable
internal fun Goldnachrichten(
    z: SpielZustand, meldungen: List<Goldmeldung>, zeigen: (KartenOrt) -> Unit, schliessen: () -> Unit,
) {
    val k=requireNotNull(z.kapitel)
    // Bei alten Meldungen ohne Feld genügen Nummer und Typ für das Bild im Zugplan.
    val gruben=k.gemeldeteGruben(meldungen).filter { it.feld!=null }
    var auswahl by rememberSaveable { mutableStateOf<Int?>(null) }
    val grube=gruben.find { it.id==auswahl } ?: gruben.firstOrNull()
    val titel=when {
        meldungen.any { it.art!=Goldereignis.ERSCHOEPFT } -> "Goldabbau"
        meldungen.size==1 && grube!=null -> "${grube.name} erschöpft"
        else -> "Erschöpfte Goldvorkommen"
    }
    BrettBeiEreignisPausieren()
    AlertDialog(onDismissRequest=schliessen, title={ Spieltext(titel) },text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(14.dp)) {
            if (grube!=null) key(grube.id) {
                if (gruben.size>1) Auswahl("Schauplatz",gruben,grube,Bau::titel) { auswahl=it.id }
                val anschluss=remember(z,meldungen,grube) {
                    val meldung=meldungen.lastOrNull { it.grube==grube.id &&
                        it.art in listOf(Goldereignis.INTEGRIERT,Goldereignis.EROBERUNG_INTEGRIERT) }
                    // Bei älteren Spielständen ist nur die Grubennummer gespeichert.
                    meldung?.let { m -> m.anschluss ?: k.zugang(grube)?.takeIf { it.besitzer==m.spieler }?.let {
                        k.goldanschluss(requireNotNull(z.karte),grube,it)
                    } }
                }
                Vorfallszene(z,null,listOf(anschluss?.grube ?: grube),anschluss=anschluss)
            }
            for ((i,m) in meldungen.withIndex()) {
                if (i>0) HorizontalDivider()
                val name=z.spieler.first { it.id==m.spieler }.name
                val bau=gruben.find { it.id==m.grube }
                val dauer = m.fund?.foerderdauer()
                val nachricht=when (m.art) {
                    Goldereignis.ERRICHTET -> if (dauer!=null) "$name hat Goldvorkommen erschlossen."
                        else "$name hat eine Goldgrube errichtet."
                    Goldereignis.INTEGRIERT -> "$name hat den Goldabbau in seine Wirtschaft integriert."
                    Goldereignis.EROBERT -> "$name hat im Krieg eine Goldgrube erobert."
                    Goldereignis.ERSCHOEPFT -> {
                        val bestand=bau?.grubengold ?: 0
                        "Das Goldvorkommen von $name ist erschöpft. Hier kann kein weiteres Gold abgebaut werden." +
                            if (bestand>0) " Vor Ort liegen noch $bestand kg Gold zur Abholung bereit." else ""
                    }
                    Goldereignis.EROBERUNG_INTEGRIERT -> "$name hat eine eroberte Goldgrube in seine Wirtschaft integriert."
                }
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.size(12.dp).background(z.kapitelfarbe(m.spieler),CircleShape))
                    Spieltext("${bau?.name ?: "Goldgrube"} № ${m.grube} · Runde ${m.runde+1}",style=MaterialTheme.typography.labelLarge)
                }
                Spieltext(nachricht,style=MaterialTheme.typography.bodyLarge)
                if (dauer!=null && m.art==Goldereignis.ERRICHTET)
                    Spieltext(dauer,style=MaterialTheme.typography.titleMedium)
            }
        }
    },confirmButton={ Button(schliessen) { Text("Verstanden") } },dismissButton={
        grube?.kartenziel()?.let { ziel ->
            Nebentaste("Wo?",zeichen=Zeichen.Karte) { schliessen(); zeigen(ziel) }
        }
    })
}
