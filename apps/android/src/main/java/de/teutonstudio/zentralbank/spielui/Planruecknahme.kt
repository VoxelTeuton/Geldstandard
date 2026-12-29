package de.teutonstudio.zentralbank.spielui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.Spieltext
import de.teutonstudio.zentralbank.schnittstelle.theme.*

internal fun Auftrag.plantext(z: SpielZustand, pausiert: Boolean=false): String {
    val k=requireNotNull(z.kapitel)
    if (istBauplan) {
        val text=beleg(k,requireNotNull(z.aktiverSpieler),pausiert)
        return if (vorgang==VERBINDEN) "Verbindung · $text" else text
    }
    fun name(wer: SpielerId)=z.spieler.firstOrNull { it.id==wer }?.name ?: wer.wert
    fun ort(n: Int)=k.fahrtziel(n)?.titel() ?: "№ $n"
    return buildList {
        add(if (vorgang==KRIEG) "Kriegserklärung" else bezeichnung)
        partner?.let { add(name(it)) }
        gegen?.let { add("gegen "+name(it)) }
        if (vorgang.betriebseinstellung || vorgang in listOf(STEGTAUSCH,IMPORT,EXPORT,UMLAGERN,FREIGEBEN,EINLAGERN,AUSLAGERN))
            add(if (vorgang==UMLAGERN) "${ort(id)} → ${ort(ziel)}" else ort(id))
        if (vorgang==MARSCH) ecke?.let { add("Ecke ${it.x}, ${it.y}") }
        goldauflage?.let { add("${name(it.zahler)} · ${it.runden} × ${it.ratentext()}") }
        val von=geben?.let { "$menge ${it.titel()}" }
        val an=nehmen?.let { "$gegenmenge ${it.titel()}" }
        if (von!=null || an!=null) add(listOfNotNull(von,an).joinToString(" → "))
        if (betrag>Geld.NULL) add(betrag.anzeige(k))
    }.joinToString(" · ")
}

@Composable
internal fun BauFortsetzen(z: SpielZustand, index: Int, kompakt: Boolean, senden: (Auftrag)->Unit) {
    var offen by remember(z,index) { mutableStateOf<Baufortsetzung?>(null) }
    Plantaste("Fortsetzen",Zeichen.Start,kompakt,Modifier.testTag("bau-fortsetzen-$index")) {
        val plan=z.baufortsetzung(index)
        if (plan.gemeinsam==null) senden(plan.einzeln) else offen=plan
    }
    val plan=offen ?: return
    val alle=requireNotNull(plan.gemeinsam)
    val pausen=requireNotNull(z.kapitel).reiche.getValue(requireNotNull(z.aktiverSpieler)).pausierteBauten
    val fehler=remember(z,alle) {
        runCatching { KapitelRegeln.schritt(z,z.auftrag(alle)) }.exceptionOrNull()
    }
    val einzelnMoeglich=remember(z,plan) {
        val probe=if (pausen[index].vorgang==ABRISS) plan.einzeln.copy(bestaetigt=true) else plan.einzeln
        runCatching { KapitelRegeln.schritt(z,z.auftrag(probe)) }.isSuccess
    }
    AlertDialog(onDismissRequest={ offen=null },modifier=Modifier.testTag("plan-fortsetzung"),
        title={ Text("Gemeinsam fortsetzen?") },
        text={
            Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Spieltext(pausen[index].plantext(z,pausiert=true),style=MaterialTheme.typography.titleSmall)
                HorizontalDivider()
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.primary) {
                        Symbol(Zeichen.Start,19.dp)
                        Text("Mitpausierte Aufträge",style=MaterialTheme.typography.titleSmall)
                    }
                }
                for (i in plan.reihenfolge) if (i!=index)
                    Spieltext("• "+pausen[i].plantext(z,pausiert=true))
                if (fehler!=null) {
                    val grund=fehler.message?.takeIf { fehler is IllegalArgumentException && it!="Failed requirement." }
                        ?: "Prüfe die Bauplätze und Vorräte."
                    Spieltext("Gemeinsames Fortsetzen nicht möglich. $grund",color=MaterialTheme.colorScheme.error)
                } else if (!einzelnMoeglich) Text("Der ausgewählte Auftrag benötigt die anderen Aufträge.")
            }
        },
        dismissButton={
            FlowRow(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Nebentaste("Abbrechen") { offen=null }
                if (einzelnMoeglich) Nebentaste("Nur diesen Auftrag",Modifier.testTag("plan-einzeln-fortsetzen")) {
                    offen=null
                    senden(plan.einzeln)
                }
            }
        },
        confirmButton={
            Button({
                offen=null
                senden(alle)
            },Modifier.testTag("plan-alle-fortsetzen"),enabled=fehler==null) { Text("Alle fortsetzen") }
        })
}

@Composable
internal fun Planaenderung(z: SpielZustand, posten: Planposten, art: Vorgang, kompakt: Boolean,
                           tag: String, senden: (Auftrag)->Unit) {
    val index=posten.schritt
    val pause=art==PLAN_PAUSIEREN
    val titel=when (art) {
        PLAN_PAUSIEREN -> "Pausieren"
        PLAN_STREICHEN -> "Streichen"
        else -> "Entfernen"
    }
    var offen by remember(z,index) { mutableStateOf<Planvorschau?>(null) }
    var hinweis by remember(z,index) { mutableStateOf<String?>(null) }
    val sperre=posten.sperre
    if (sperre!=null) {
        IconButton({ hinweis=sperre },Modifier.testTag("$tag-gesperrt").semantics {
            contentDescription="Rücknahme gesperrt. $sperre"
        }) { Symbol(Zeichen.Schloss) }
    } else if (index!=null) Plantaste(titel,if (pause) Zeichen.Pause else Zeichen.Abriss,kompakt,Modifier.testTag(tag)) {
        val v=try {
            z.planvorschau(art,index)
        } catch (e: IllegalArgumentException) {
            hinweis=e.message ?: "Der Eintrag kann nicht mehr geändert werden."
            return@Plantaste
        }
        if (v.folgen.isEmpty()) senden(v.befehl) else offen=v
    }
    hinweis?.let { text ->
        AlertDialog(onDismissRequest={ hinweis=null },title={ Text("Rücknahme gesperrt") },
            text={ Text(text) },confirmButton={ Button({ hinweis=null }) { Text("Verstanden") } })
    }
    offen?.let { v ->
        AlertDialog(onDismissRequest={ offen=null },modifier=Modifier.testTag("plan-abhaengigkeiten"),
            title={ Text("Weitere Aufträge betroffen") },
            text={
                Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    Text("Wenn du diesen Auftrag ${if (pause) "pausierst" else "entfernst"}, ändert sich auch der übrige Zugplan.")
                    Spieltext(v.ziel.plantext(z),style=MaterialTheme.typography.titleSmall)
                    for (pausieren in listOf(true,false)) {
                        val gruppe=v.folgen.filter { it.pausieren==pausieren }
                        if (gruppe.isEmpty()) continue
                        HorizontalDivider()
                        val farbe=if (pausieren) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            CompositionLocalProvider(LocalContentColor provides farbe) {
                                Symbol(if (pausieren) Zeichen.Pause else Zeichen.Abriss,19.dp)
                                Text(if (pausieren) "Wird pausiert" else "Wird entfernt",style=MaterialTheme.typography.titleSmall)
                            }
                        }
                        for (folge in gruppe) Spieltext("• "+folge.auftrag.plantext(z))
                    }
                }
            },
            dismissButton={ Nebentaste("Abbrechen") { offen=null } },
            confirmButton={
                Button({
                    offen=null
                    senden(v.befehl)
                },Modifier.testTag("plan-folgen-bestaetigen")) { Text("Änderungen bestätigen") }
            })
    }
}
