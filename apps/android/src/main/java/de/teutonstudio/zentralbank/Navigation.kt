package de.teutonstudio.zentralbank

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import de.teutonstudio.zentralbank.anwendung.SpielstandUebersicht
import de.teutonstudio.zentralbank.datenbank.GameViewModel
import de.teutonstudio.zentralbank.datenbank.Spiel
import de.teutonstudio.zentralbank.fachlogik.modell.ZugPhase
import de.teutonstudio.zentralbank.netzwerk.NetzwerkSpeicher
import de.teutonstudio.zentralbank.netzwerk.netzwerkOrdner
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.KatalogRahmen
import de.teutonstudio.zentralbank.schnittstelle.ausgabe.zeigeSpieler
import de.teutonstudio.zentralbank.schnittstelle.eingabe.HandelDialog
import de.teutonstudio.zentralbank.schnittstelle.eingabe.SpielerPasswortDialog
import de.teutonstudio.zentralbank.schnittstelle.eingabe.Titel
import de.teutonstudio.zentralbank.schnittstelle.kategorien.AktivePartien
import de.teutonstudio.zentralbank.schnittstelle.kategorien.Hauptmenü
import de.teutonstudio.zentralbank.schnittstelle.kategorien.LebensraeumeVerwalten
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielErstellen
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielLaden
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielanlageViewModel
import de.teutonstudio.zentralbank.schnittstelle.kategorien.SpielstaendeVerwalten
import de.teutonstudio.zentralbank.schnittstelle.kategorien.zeigeAussenhandel
import de.teutonstudio.zentralbank.schnittstelle.kategorien.zeigeMarktplatz
import de.teutonstudio.zentralbank.spielbrett.RundenwechselNachtAnzeige
import de.teutonstudio.zentralbank.spielbrett.rememberNachtFortschritt
import de.teutonstudio.zentralbank.spielui.EventDatenseite
import de.teutonstudio.zentralbank.spielui.SpielEventReducer
import de.teutonstudio.zentralbank.spielui.collectAsReferenzState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun Screen.navigiere(navController: NavHostController): () -> Unit = { navController.navigate(route = this.route) }

@Composable
private fun GameViewModel.gespeichertePartien(netzwerk: Boolean): List<SpielstandUebersicht> {
    val spiele = spielstaende.collectAsReferenzState().value
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    return produceState(emptyList<SpielstandUebersicht>(), lifecycle, spiele, netzwerk) {
        // Beim Hosten kann sich die Bindung ändern, auch wenn Room keinen neuen Stand meldet.
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value = withContext(Dispatchers.IO) {
                NetzwerkSpeicher(context.netzwerkOrdner).spielstaende(spiele, netzwerk)
            }
        }
    }.value
}

internal data class PasswortAnfrage(
    val spielerNamen: List<String>,
    val aktion: () -> Unit,
    val beiAbbruch: () -> Unit = {},
)

@Composable
private fun MitAktuellemSpiel(
    viewModel: GameViewModel,
    navController: NavHostController,
    inhalt: @Composable (Spiel) -> Unit,
) {
    val spiel = viewModel.aktuellesSpielOderNull
    if (spiel == null) {
        LaunchedEffect(navController) {
            navController.navigate(Screen.StartScreen.route) {
                popUpTo(Screen.StartScreen.route) { inclusive = false }
                launchSingleTop = true
            }
        }
    } else {
        inhalt(spiel)
    }
}

sealed class Screen(val route: String) {
    object StartScreen: Screen(route = "main_screen")
    object Lernen: Screen(route = "lernen")
    object NewGame: Screen(route = "new_game")
    object LoadGame: Screen(route = "load_game")
    object AktivePartien: Screen(route = "aktive_partien")
    object Lebensraeume: Screen(route = "lebensraeume")
    object Vorlagen: Screen(route = "vorlagen")
    object Spielstaende: Screen(route = "spielstaende")
    object Game: Screen(route = "game")
    object GameMap: Screen(route = "game_map")
    object PlayerSaldo: Screen(route = "player_saldo")
    object DebtSaldo: Screen(route = "debt_saldo")
    object MarketSaldo: Screen(route = "market_saldo")
    object ForeignSaldo: Screen(route = "foreign_saldo")
    object PriceIndex: Screen(route = "price_index")
    object NewTrade: Screen(route = "new_trade")
    object NewCredit: Screen(route = "new_credit")
    object NewBuild: Screen(route = "new_build")
}

@Composable
fun Navigation(viewModel: GameViewModel) {
    val navController = rememberNavController()
    val aktuelleRoute = navController.currentBackStackEntryAsState().value?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }
    val rundenwechselZustand by viewModel.rundenwechselAnzeige.collectAsReferenzState()
    val nachtFortschritt = rememberNachtFortschritt(rundenwechselZustand?.rundenzähler) {
        viewModel.rundenwechselAngezeigt()
    }

    LaunchedEffect(viewModel) {
        viewModel.spielFehler.collect { meldung ->
            snackbarHostState.showSnackbar(meldung)
        }
    }

    KatalogRahmen(
        leiste = aktuelleRoute != null && aktuelleRoute !in setOf(Screen.StartScreen.route, Screen.Game.route, Screen.Lernen.route),
    ) {
    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbarHostState) },
        ) { innenabstand ->
            NavHost(
                navController = navController,
                startDestination = Screen.StartScreen.route,
                modifier = Modifier.padding(innenabstand),
            ) {
            composable(route = Screen.StartScreen.route) {
                val spielstaende = viewModel.spielstaende.collectAsReferenzState().value
                Hauptmenü(
                    Screen.NewGame.navigiere(navController),
                    Screen.LoadGame.navigiere(navController),
                    Screen.Lebensraeume.navigiere(navController),
                    beiAktivePartien = Screen.AktivePartien.navigiere(navController),
                    beiVorlagen = Screen.Vorlagen.navigiere(navController),
                    beiLernen = Screen.Lernen.navigiere(navController),
                    letzte = remember(spielstaende) {
                        de.teutonstudio.zentralbank.schnittstelle.kategorien.letztePartie(spielstaende)
                    },
                    beiFortsetzen = { id ->
                        viewModel.ladeSpiel(id) {
                            navController.navigate(Screen.Game.route) {
                                popUpTo(Screen.StartScreen.route)
                                launchSingleTop = true
                            }
                        }
                    },
                    beiJetztSpielen = {
                        viewModel.erstelleSchnellspiel {
                            navController.navigate(Screen.Game.route) {
                                popUpTo(Screen.StartScreen.route)
                                launchSingleTop = true
                            }
                        }
                    },
                    spielstartLaeuft = viewModel.spielstartLaeuft.collectAsReferenzState().value,
                )
            }

            composable(route = Screen.Lernen.route) {
                val start = remember(it) { navController.getBackStackEntry(Screen.StartScreen.route) }
                de.teutonstudio.zentralbank.spielui.Lernbildschirm(
                    modell = viewModel(viewModelStoreOwner = start),
                    zurueck = { navController.popBackStack() },
                    freiesSpiel = { stand ->
                        viewModel.lernspielFortsetzen(stand) {
                            navController.navigate(Screen.Game.route) { popUpTo(Screen.StartScreen.route) }
                        }
                    },
                )
            }

            composable(route = Screen.Vorlagen.route) {
                Titel(beiZurück = { navController.popBackStack() }) {
                    LebensraeumeVerwalten(nurVorlagen = true)
                }
            }

            composable(route = Screen.Lebensraeume.route) {
                Titel(beiZurück = { navController.popBackStack() }) {
                    LebensraeumeVerwalten(modifier = Modifier.fillMaxSize())
                }
            }

            composable(route = Screen.NewGame.route) { eintrag ->
                val spielanlage: SpielanlageViewModel = viewModel(viewModelStoreOwner = eintrag)
                SpielErstellen(
                    entwurf = spielanlage.entwurf,
                    nachAbbruch = { navController.popBackStack() },
                    erstelleSpiel = viewModel::erstelleSpiel,
                    nachAbschluß = {
                        navController.navigate(Screen.Game.route) {
                            popUpTo(Screen.NewGame.route) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(route = Screen.AktivePartien.route) {
                AktivePartien(
                    gastgeber = viewModel.gespeichertePartien(netzwerk = true),
                    beiLoeschen = viewModel.vernichteSpiel,
                    beiAbbruch = { navController.popBackStack() },
                )
            }

            composable(route = Screen.Spielstaende.route) {
                SpielstaendeVerwalten(
                    beiAbbruch = { navController.popBackStack() },
                    beiLoeschen = viewModel.vernichteSpiel,
                    beiNeustart = { id -> viewModel.spielNeuStarten(id, Screen.Game.navigiere(navController)) },
                    laedt = viewModel.spielstartLaeuft.collectAsReferenzState().value,
                    spielstaende = viewModel.gespeichertePartien(netzwerk = false),
                )
            }

            composable(route = Screen.LoadGame.route) {
                SpielLaden(
                    { navController.popBackStack() },
                    viewModel.ladeSpiel,
                    Screen.Game.navigiere(navController),
                    viewModel.gespeichertePartien(netzwerk = false),
                    beiVerwalten = Screen.Spielstaende.navigiere(navController),
                    importieren = viewModel::spielImportieren,
                    exportieren = viewModel::spielExportieren,
                    verlaufLaden = viewModel::rundenverlauf,
                    beiRunde = { verlauf, runde ->
                        viewModel.rundeLaden(verlauf, runde, Screen.Game.navigiere(navController))
                    },
                    beiNeustart = { id -> viewModel.spielNeuStarten(id, Screen.Game.navigiere(navController)) },
                    laedt = viewModel.spielstartLaeuft.collectAsReferenzState().value,
                )
            }

        composable(route = Screen.Game.route) {
            MitAktuellemSpiel(viewModel, navController) { spiel ->
                val spielZustand = viewModel.spielZustand.collectAsReferenzState().value
                if (spielZustand?.kapitel != null) {
                    KapitelSpielRoute(spielZustand, viewModel, navController)
                } else {
                    EreignisSpielRoute(
                        spiel, spielZustand, viewModel, navController, nachtFortschritt,
                        rundenwechselAktiv = rundenwechselZustand != null,
                    )
                }
            }
        }

        // Kompatibilität für bereits gespeicherte Navigationszustände: Seit mk2
        // gibt es nur noch einen Spielrahmen für Runde 0 und reguläre Runden.
        composable(route = Screen.GameMap.route) {
            LaunchedEffect(Unit) {
                navController.navigate(Screen.Game.route) {
                    popUpTo(Screen.GameMap.route) { inclusive = true }
                    launchSingleTop = true
                }
            }
        }

        composable(route = Screen.PlayerSaldo.route) { // TODO
            MitAktuellemSpiel(viewModel, navController) { spiel ->
                val spielZustand = viewModel.spielZustand.collectAsReferenzState().value
                val rundenZustaende = viewModel.rundenZustaende.collectAsReferenzState().value
                Titel(Screen.Game.navigiere(navController)) {
                    zeigeSpieler(
                        spiel = spiel,
                        spielZustand = spielZustand,
                        rundenZustaende = rundenZustaende,
                        konfliktAktionenAktiv = spielZustand?.zugStatus?.phase in listOf(ZugPhase.Zug, ZugPhase.Epizug),
                        onDeclareWar = { (aggressor, verteidiger) ->
                            viewModel.kriegErklaeren(aggressor, verteidiger)
                        },
                        onDeclarePeace = { (spielerA, spielerB) ->
                            viewModel.friedenSchliessen(spielerA, spielerB)
                        },
                    )
                }
            }
        }

        // Alte Navigationsziele öffnen dieselbe Verwaltung wie das Spielbrett.
        listOf(Screen.DebtSaldo, Screen.NewCredit).forEach { ziel ->
            composable(route = ziel.route) {
                MitAktuellemSpiel(viewModel, navController) {
                    LaunchedEffect(ziel) {
                        val bereich = viewModel.eventArbeitsbereich.value
                        viewModel.eventArbeitsbereichSpeichern(if (ziel == Screen.NewCredit)
                            SpielEventReducer.anleiheOeffnen(bereich)
                        else SpielEventReducer.datenseiteOeffnen(bereich, EventDatenseite.SCHULDEN))
                        if (!navController.popBackStack(Screen.Game.route, false)) navController.navigate(Screen.Game.route)
                    }
                }
            }
        }

        composable(route = Screen.MarketSaldo.route) {
            MitAktuellemSpiel(viewModel, navController) { spiel ->
                Titel(Screen.Game.navigiere(navController)) {
                    zeigeMarktplatz(
                        spiel = spiel,
                        onWarenkorbAendern = viewModel::aktualisiereWarenkorb,
                        fachzustand = viewModel.spielZustand.collectAsReferenzState().value,
                    )
                }
            }
        }

        composable(route = Screen.ForeignSaldo.route) {
            MitAktuellemSpiel(viewModel, navController) { spiel ->
                Titel(Screen.Game.navigiere(navController)) {
                    zeigeAussenhandel(spiel)
                }
            }
        }

        composable(route = Screen.NewTrade.route) {
            MitAktuellemSpiel(viewModel, navController) { spiel ->
                var passwortAnfrage by remember(spiel) { mutableStateOf<PasswortAnfrage?>(null) }
                fun nachPasswort(spielerNamen: Collection<String>, aktion: () -> Unit) {
                    val geschuetzteSpieler = viewModel.passwortGeschuetzteSpieler(spielerNamen)
                    if (geschuetzteSpieler.isEmpty()) aktion()
                    else passwortAnfrage = PasswortAnfrage(geschuetzteSpieler, aktion)
                }
                HandelDialog(
                    spiel = spiel,
                    onDismiss = { navController.popBackStack() },
                    onCreateRohstoff = { handel ->
                        nachPasswort(listOf(handel.besitzer.name, handel.erwerber.name)) {
                            if (viewModel.erfasseRohstoffhandel(handel)) {
                                navController.popBackStack()
                            }
                        }
                    },
                    beiAnleihen = { navController.navigate(Screen.DebtSaldo.route) },
                    onCreateAnleihe = { handel ->
                        nachPasswort(listOf(handel.besitzer.name, handel.erwerber.name)) {
                            if (viewModel.erfasseAnleihenhandel(handel)) {
                                navController.popBackStack()
                            }
                        }
                    },
                )
                passwortAnfrage?.let { anfrage ->
                    SpielerPasswortDialog(
                        spielerNamen = anfrage.spielerNamen,
                        beiAbbruch = { passwortAnfrage = null },
                        beiBestaetigen = { passwoerter ->
                            if (viewModel.pruefeSpielerPasswoerter(passwoerter)) {
                                passwortAnfrage = null
                                anfrage.aktion()
                                true
                            } else false
                        },
                    )
                }
            }
        }

        composable(route = Screen.NewBuild.route) {
            Titel(Screen.Game.navigiere(navController)) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {}
            }
        }
            }
        }

        rundenwechselZustand?.let { zustand ->
            if (nachtFortschritt != null) RundenwechselNachtAnzeige(zustand.rundenzähler, nachtFortschritt)
        }
    }
    }
}
