package de.teutonstudio.zentralbank.spielui

import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerId
import de.teutonstudio.zentralbank.fachlogik.modell.ZugPhase

/** Handel und Finanzen bleiben im gespeicherten Arbeitsbereich. Diese Seiten sind lokale UI. */
internal enum class Zusatzseite { MEHR, VORRAETE, ZUGPLAN, ZUGPLAN_VON_UNTEN }

@Stable
class Spielseiten internal constructor(
    private val auswahl: MutableState<Zusatzseite?>,
    internal val zustand: SaveableStateHolder,
) {
    internal var offen by auswahl
    internal val zugplan get() = offen == Zusatzseite.ZUGPLAN || offen == Zusatzseite.ZUGPLAN_VON_UNTEN
    internal val vonUnten get() = offen == Zusatzseite.VORRAETE || offen == Zusatzseite.ZUGPLAN_VON_UNTEN

    internal fun schliessen(seite: Zusatzseite) {
        zustand.removeState(if (zugplan) Zusatzseite.ZUGPLAN.name else seite.name)
        offen = null
    }
}

@Composable
internal fun rememberSpielseiten(
    platz: SpielerId?, zug: Long? = null, phase: ZugPhase? = null,
): Spielseiten = key(platz?.wert, zug, phase) {
    val auswahl = rememberSaveable { mutableStateOf<Zusatzseite?>(null) }
    val zustand = rememberSaveableStateHolder()
    remember(auswahl, zustand) { Spielseiten(auswahl, zustand) }
}

/** Dialoge liegen in eigenen Fenstern. Nur das vorderste Fenster bietet die Spielleisten an. */
internal class Spielebene {
    var kinder by mutableIntStateOf(0)
    var ereignisse by mutableIntStateOf(0)
}

internal class Spielleisten(
    val kopf: @Composable (vorWechsel: () -> Unit) -> Unit,
    val fuss: @Composable (vorWechsel: () -> Unit) -> Unit,
    val seiten: Spielseiten,
    val ebene: Spielebene,
    val vorWechsel: (() -> Unit)? = null,
)

internal val LocalBestandszeile = compositionLocalOf<(@Composable () -> Unit)?> { null }
internal val LocalSpielleisten = compositionLocalOf<Spielleisten?> { null }
internal val LocalVonUnten = compositionLocalOf { false }

/** Nur ein deckender SpielVollbildDialog verdeckt die Ebene. Bei einem
 * seitlichen Zugplan oder einer kleinen Rückfrage bleibt das Brett sichtbar. */
@Composable
internal fun spielebeneSichtbar() = (LocalSpielleisten.current?.ebene?.kinder ?: 0) == 0

/** Ereignisdialoge haben ein eigenes Fenster. Das Brett behält sein letztes Bild,
 * während die 3D-Szene des Dialogs weiterläuft. */
@Composable
internal fun spielbrettAktiv() = spielebeneSichtbar() && (LocalSpielleisten.current?.ebene?.ereignisse ?: 0) == 0

@Composable
internal fun BrettBeiEreignisPausieren() {
    val ebene = LocalSpielleisten.current?.ebene ?: return
    DisposableEffect(ebene) {
        ebene.ereignisse++
        onDispose { ebene.ereignisse-- }
    }
}

@Composable
internal fun Spielseiten.Zusatzinhalt(
    lager: (@Composable (schliessen: () -> Unit) -> Unit)?,
    plan: (@Composable (weiterplanen: () -> Unit) -> Unit)?,
) {
    val seite = offen ?: return
    if (seite == Zusatzseite.MEHR) return
    val inhalt = if (zugplan) plan else lager
    if (inhalt == null) {
        LaunchedEffect(seite) { schliessen(seite) }
        return
    }
    val schluessel = if (zugplan) Zusatzseite.ZUGPLAN else Zusatzseite.VORRAETE
    CompositionLocalProvider(LocalVonUnten provides vonUnten) {
        zustand.SaveableStateProvider(schluessel.name) {
            inhalt {
                if (seite == Zusatzseite.VORRAETE) schliessen(seite) else offen = null
            }
        }
    }
}
