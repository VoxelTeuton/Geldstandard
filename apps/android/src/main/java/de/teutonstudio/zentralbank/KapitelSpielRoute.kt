package de.teutonstudio.zentralbank

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.navigation.NavHostController
import de.teutonstudio.zentralbank.datenbank.GameViewModel
import de.teutonstudio.zentralbank.fachlogik.aktion.SpielAktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang
import de.teutonstudio.zentralbank.fachlogik.kapitel.brauchtFreigabe
import de.teutonstudio.zentralbank.fachlogik.kapitel.kapitelsicht
import de.teutonstudio.zentralbank.fachlogik.modell.SpielZustand
import de.teutonstudio.zentralbank.fachlogik.modell.SpielerSteuerung
import de.teutonstudio.zentralbank.schnittstelle.eingabe.SpielerPasswortDialog
import de.teutonstudio.zentralbank.spielui.BotSpielLeiste
import de.teutonstudio.zentralbank.spielui.collectAsReferenzState

@Composable
internal fun KapitelSpielRoute(
    spielZustand: SpielZustand,
    viewModel: GameViewModel,
    navController: NavHostController,
) {
    val ich = requireNotNull(spielZustand.aktiverSpieler)
    val sicht = remember(spielZustand) { spielZustand.kapitelsicht(ich) }
    var freigabe by remember(ich, spielZustand.zugStatus?.zugId) { mutableStateOf<SpielAktion.Kapitel?>(null) }
    fun geschuetzt(aktion: SpielAktion.Kapitel): List<String> {
        val partner = aktion.auftrag.partner.takeIf { aktion.auftrag.vorgang==Vorgang.DIREKTTAUSCH }
        val namen = spielZustand.spieler.filter {
            it.steuerung==SpielerSteuerung.MENSCH && (it.id==ich || it.id==partner)
        }.map { it.name }
        return viewModel.passwortGeschuetzteSpieler(namen)
    }
    freigabe?.let { aktion ->
        SpielerPasswortDialog(
            spielerNamen = geschuetzt(aktion), beiAbbruch = { freigabe=null },
            beiBestaetigen = { werte ->
                val ok = viewModel.pruefeSpielerPasswoerter(werte)
                if(ok) { freigabe=null; viewModel.aktionAnwenden(aktion) }
                ok
            },
        )
    }
    de.teutonstudio.zentralbank.spielui.KapitelSpiel(sicht, ich, { aktion ->
        if(aktion is SpielAktion.Kapitel && aktion.auftrag.brauchtFreigabe && geschuetzt(aktion).isNotEmpty())
            freigabe=aktion
        else viewModel.aktionAnwenden(aktion)
    }, {
        viewModel.spielstandBeenden(nachBeenden = { navController.popBackStack(Screen.StartScreen.route, false) })
    }, { viewModel.alleinWeiterspielen() },
        rueckblick = viewModel.rueckblick(),
        botMenue = if (sicht.spieler.any { it.steuerung==SpielerSteuerung.BOT }) {
            { schliessen -> BotSpielLeiste(stand=sicht,beiStandortGezeigt=schliessen,status=viewModel.botStatus.collectAsReferenzState().value,
                beiPause=viewModel::botPause,beiAntwort={ _, a -> viewModel.aktionAnwenden(a) }) }
        } else null)
}
