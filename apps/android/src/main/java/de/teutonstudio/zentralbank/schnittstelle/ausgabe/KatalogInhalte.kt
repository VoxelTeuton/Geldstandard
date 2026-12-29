package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.daten.zuordnung.zuRohstoffe
import de.teutonstudio.zentralbank.fachlogik.kapitel.Fahrzeug
import de.teutonstudio.zentralbank.fachlogik.kapitel.truppenkosten
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Bohrinsel
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp
import de.teutonstudio.zentralbank.fachlogik.modell.Fuhrpark
import de.teutonstudio.zentralbank.fachlogik.modell.KriegsEinheitTyp
import de.teutonstudio.zentralbank.fachlogik.modell.ProduktionsArt
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff
import de.teutonstudio.zentralbank.fachlogik.modell.bauKosten
import de.teutonstudio.zentralbank.fachlogik.modell.benoetigtesVorkommen
import de.teutonstudio.zentralbank.fachlogik.modell.gruppenBewegungsKosten
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset

internal enum class KatalogBereich(val titel: String) {
    WIRTSCHAFT("Wirtschaft"),
    INFRASTRUKTUR("Infrastruktur"),
    MILITAER("Militär"),
    ROHSTOFFE("Rohstoffe"),
}

internal enum class KatalogPiktogramm {
    UEBERSICHT, INSTANDHALTUNG, BAHNHOF, FISCH, PANZER, KRIEGSSCHIFF, BELAGERUNG, TRENNUNG, MARK, ANLEIHE,
}

internal data class KatalogAngabe(val titel: String, val text: String)

internal enum class KatalogRohstoffArt { BAU, FIX, VARIABEL, FIXER_ERTRAG, VARIABLER_ERTRAG }

internal data class KatalogRohstoffe(val art: KatalogRohstoffArt, val titel: String, val mengen: Map<Rohstoff, Int>)

internal data class KatalogEintrag(
    val id: String,
    val titel: String,
    val beschreibung: String,
    val symbol: Int? = null,
    val piktogramm: KatalogPiktogramm? = null,
    val modell: SpielbrettModellAsset? = null,
    val kurzTitel: String = titel,
    val rohstoffe: List<KatalogRohstoffe> = emptyList(),
    val angaben: List<KatalogAngabe> = emptyList(),
    val szenario: KatalogSzenario? = null,
    val suchbegriffe: String = "",
    val verlinkbar: Boolean = true,
    val historisch: Boolean = false,
    val baukostenRohstoffstandard: Map<Rohstoff, Int>? = null,
)

private fun wirtschaftseinheit(typ: BauteilTyp, titel: String, beschreibung: String): KatalogEintrag {
    val standort = when (typ) {
        BauteilTyp.VIEHHOF, BauteilTyp.ACKERBAU -> "Ebene"
        BauteilTyp.ANGLER -> "Teich oder Küste"
        BauteilTyp.FOERSTER -> "Wald"
        else -> typ.benoetigtesVorkommen?.let { "Landfeld mit passendem Vorkommen (${it.anzeigeName})" }
            ?: "Geeignetes Landfeld"
    }
    val verarbeitung = typ.produktionsArt == ProduktionsArt.VERARBEITUNG
    val ertragArt = if (verarbeitung) KatalogRohstoffArt.VARIABLER_ERTRAG else KatalogRohstoffArt.FIXER_ERTRAG
    val ertragTitel = if (verarbeitung) "Ertrag je Lauf" else "Grundertrag"
    val betrieb = when (typ.produktionsArt) {
        ProduktionsArt.ABBAU -> "Der zuständige Verwaltungsstandort bestimmt den Faktor für den Grundertrag."
        ProduktionsArt.VERARBEITUNG -> if (typ == BauteilTyp.METZGER)
            "Beide Rezepte teilen sich drei Läufe pro Zug. Der Standortfaktor erhöht die Zahl auf sechs oder neun. Die Eigenversorgung zählt mit."
        else "Für freiwillige Läufe muss der Verwaltungsstandort versorgt sein. Sein Produktionsfaktor bestimmt die maximale Zahl der Läufe."
        ProduktionsArt.KEINE -> null
    }
    return KatalogEintrag(
        id = typ.name,
        titel = titel,
        beschreibung = beschreibung,
        symbol = typ.bauteilIconPfadOderNull(),
        modell = SpielbrettModellAsset.fuerBauteil(typ),
        rohstoffe = buildList {
            add(KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", typ.kosten))
            typ.rezepte.filter { it.verbrauch.isNotEmpty() }.forEach { rezept ->
                add(KatalogRohstoffe(KatalogRohstoffArt.VARIABEL, "Einsatz je Lauf", rezept.verbrauch))
            }
            if (typ.ertrag.isNotEmpty()) add(KatalogRohstoffe(ertragArt, ertragTitel, typ.ertrag))
        },
        angaben = buildList {
            add(KatalogAngabe("Bauplatz", standort))
            if (betrieb != null) add(KatalogAngabe("Betrieb", betrieb))
        },
    ).mitKapitelkosten(typ)
}

private val wirtschaft = listOf(
    wirtschaftseinheit(BauteilTyp.GESCHAEFTSBANK, "Geschäftsbank",
        "Erst im Fiatstandard kauft die Geschäftsbank Anleihen mit einem Kredit der Zentralbank. Der Standortbonus bestimmt, ob sie eine, zwei oder drei Anleihen gleichzeitig halten kann.").let { bank ->
        bank.copy(angaben = bank.angaben + listOf(
            KatalogAngabe("Bankgrenze",
                "Bei Ausgabe und Neuverschuldung darf der Nennwert je Bankanleihe höchstens 10 % deines Marktwerts zu Zugbeginn betragen. Neue Bauten zählen ab deinem nächsten Zug."),
            KatalogAngabe("Schuldenregister",
                "Banken und private Geldgeber zählen gemeinsam. Eine Bank darf die Gesamtschulden auf höchstens 40 % des Marktwerts erhöhen. Zinsen und Tilgungsrücklage dürfen höchstens die Hälfte des mittleren Ertrags der letzten fünf Züge binden. Das freie Guthaben muss die Zinsen der gesamten Laufzeit decken. Private Kredite vereinbart ihr frei."),
            KatalogAngabe("Sicherheiten",
                "Fertige, intakte Bauten zählen zum Materialwert. Gegenforderungen werden je Reich verrechnet. Je nach Bonität des Schuldners zählen 90, 75, 50, 20 oder 0 % der verbleibenden Forderung."),
            KatalogAngabe("Zins und Rückzahlung",
                "Zum Leitzins kommen je Laufzeitrunde 0,1 Prozentpunkte und je nach Bonität 0,5 bis 4 Prozentpunkte hinzu. Ab der Folgerunde sind die Zinsen je Zug fällig. Bei vorzeitiger Tilgung entfallen künftige Zinsen. Zahlungsrückstände sperren weitere Bankkredite."),
            KatalogAngabe("Maximale Laufzeit",
                "Hauptbahnhof 15 Runden, Großbahnhof oder Großhafen 8, Bahnhof oder Hafen 5. Außerhalb der Radien bietet die Bank direkt am eigenen, erreichbaren Gleis einen Platz für bis zu 2 Runden."),
            KatalogAngabe("Einzugsgebiete",
                "Es gelten die längste zulässige Laufzeit und der höchste erreichbare Ringbonus. Bei Belagerung zählen für neue Käufe und Ablösungen die verbleibenden Anschlüsse. Laufende Anleihen behalten ihre Konditionen und Plätze."),
            KatalogAngabe("Bankmodelle",
                "Im ersten Drittel der Laufzeit gilt Stufe 3, im zweiten Stufe 2 und im letzten Stufe 1. Die Bank zeigt die höchste Stufe der gehaltenen Anleihen, ohne Anleihen Stufe 0."),
        ))
    },
    wirtschaftseinheit(BauteilTyp.VIEHHOF, "Viehzucht", "Liefert Fleisch für die Metzgerei und Wolle für die Netze der Fischzucht."),
    wirtschaftseinheit(BauteilTyp.ANGLER, "Fischzucht", "Verbraucht Wolle für ihre Netze und liefert Fisch an die Metzgerei."),
    wirtschaftseinheit(BauteilTyp.METZGER, "Metzgerei", "Verarbeitet je Lauf ein Fleisch oder einen Fisch zu einer Nahrung. Für die Eigenversorgung nutzt sie zuerst Fleisch. Für den Fischfang wird örtliche Wolle benötigt."),
    wirtschaftseinheit(BauteilTyp.ACKERBAU, "Ackerbau", "Liefert Getreide für Windmühle und Brauerei. Im Rohstoffstandard erntest du im inneren Ring 2 Getreide pro Zug, im äußeren 1. Danach bestimmt der Standortfaktor den Ertrag."),
    wirtschaftseinheit(BauteilTyp.WINDMUEHLE, "Windmühle", "Mahlt je Lauf 1 Getreide zu 2 Mehl für die Bäckerei."),
    wirtschaftseinheit(BauteilTyp.BAECKER, "Bäckerei", "Backt je Lauf aus 2 Mehl 3 Brote. Das ergibt 3 Nahrung."),
    wirtschaftseinheit(BauteilTyp.FOERSTER, "Förster", "Liefert im Wald je Standortfaktor einen Baumstamm."),
    wirtschaftseinheit(BauteilTyp.BRAUEREI, "Brauerei", "Verarbeitet je Lauf zwei Getreide direkt zu einer Einheit Nahrung."),
    wirtschaftseinheit(BauteilTyp.SYNTHETIK_KOHLEWERK, "Synthetik-Kohlewerk", "Verkohlt je Lauf einen Baumstamm zu Holzkohle. Sie zählt im Lager und bei jedem Verbraucher als eine Einheit Kohle."),
    wirtschaftseinheit(BauteilTyp.SCHREINER, "Schreiner", "Sägt je Lauf einen Baumstamm zu zwei Brettern für Gebäude, Kutschen, Segelboote und Schienen."),
    wirtschaftseinheit(BauteilTyp.LEHMINE, "Lehmmine", "Baut Lehm für das Ziegelwerk ab."),
    wirtschaftseinheit(BauteilTyp.ZIEGELBRENNER, "Ziegelwerk", "Verarbeitet Lehm zu Ziegeln für den Bau."),
    wirtschaftseinheit(BauteilTyp.KOHLEMINE, "Kohlemine", "Liefert Kohle zur Versorgung von Bahnhöfen und für die Verarbeitung."),
    wirtschaftseinheit(BauteilTyp.GOLDMINE, "Goldmine", "Fördert Gold. Vor der Renovierung heißt sie Goldgrube."),
    wirtschaftseinheit(BauteilTyp.EISENMINE, "Eisenmine", "Gewinnt Eisen für das Stahlwerk."),
    wirtschaftseinheit(BauteilTyp.STAHLFABRIK, "Stahlwerk", "Verarbeitet Eisen und Kohle zu Stahl für Infrastruktur und Einheiten."),
    wirtschaftseinheit(BauteilTyp.BOHRTURM, "Bohrturm", "Fördert Rohöl an Land für die Raffinerie."),
    wirtschaftseinheit(BauteilTyp.RAFFINERIE, "Raffinerie", "Verarbeitet Rohöl zu Diesel und Schweröl."),
    wirtschaftseinheit(BauteilTyp.SYNTHETIK_RAFFINERIE, "Synthetik-Raffinerie", "Gewinnt Diesel und Schweröl aus Kohle."),
    KatalogEintrag(
        id = "BOHRINSEL",
        titel = "Bohrinsel",
        beschreibung = "Fördert zu Beginn des eigenen Zugs Rohöl. Eigene Bohrinseln mit einer gemeinsamen Feldkante bilden eine Gruppe. Ein Frachter bringt das Rohöl der ganzen Gruppe zu einem eigenen Hafen.",
        symbol = R.drawable.wirtschaftseinheit_bohrinsel,
        modell = SpielbrettModellAsset.BOHRINSEL,
        rohstoffe = listOf(
            KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", BauteilTyp.BOHRTURM.kosten),
            KatalogRohstoffe(KatalogRohstoffArt.FIXER_ERTRAG, "Ertrag je Zug", mapOf(Rohstoff.ROHOEL to Bohrinsel.ROHOEL_JE_PROZUG)),
        ),
        angaben = listOf(
            KatalogAngabe("Bauplatz", "Unter Bauen → Frachter & Öl → Bohrinseln findest du freie Wasserölvorkommen. Wähle eines aus und tippe auf Bohrinsel."),
            KatalogAngabe("Ölauftrag", "Wähle an der eigenen Bohrinsel einen Hafen mit einem freien Frachter und Liegeplatz. Ab dem nächsten eigenen Zug holt das Schiff je Zug bis zu fünf Einheiten Rohöl für die ganze Gruppe ab."),
        ),
    ),
)

private fun verwaltungsstandort(
    typ: EckGebaeudeTyp,
    titel: String,
    beschreibung: String,
    bau: String,
    aufwertung: Boolean = false,
): KatalogEintrag {
    val bauteil = BauteilTyp.valueOf(typ.name)
    return KatalogEintrag(
        id = typ.name,
        titel = titel,
        beschreibung = beschreibung,
        symbol = bauteil.bauteilIconPfadOderNull(),
        suchbegriffe = "Ertragsringe Einzugsgebiet Produktionsfaktor Fuhrpark Dampflok Diesellok Lkw Lastkraftwagen",
        modell = SpielbrettModellAsset.fuerBauteil(bauteil),
        rohstoffe = buildList {
            if (bauteil.kosten.isNotEmpty()) {
                add(KatalogRohstoffe(KatalogRohstoffArt.BAU, if (aufwertung) "Aufwertungskosten" else "Baukosten", bauteil.kosten))
            }
            add(KatalogRohstoffe(KatalogRohstoffArt.FIX, "Versorgung je Zug", bauteil.verbrauch))
        },
        angaben = buildList {
            add(KatalogAngabe(if (aufwertung) "Aufwertung" else "Bauplatz", bau))
            add(KatalogAngabe("Schienenrichtungen", "Bis zu ${typ.maximaleSchienenrichtungen}"))
            add(KatalogAngabe("Lokomotive", "Im Zugplan unter Fixkosten kannst du sofort oder ab der nächsten Runde wechseln. Die Diesellok ersetzt jede Kohle durch 2 Diesel." +
                if (typ.frachterLiegeplaetze > 0) " Der Schwerölbedarf bleibt gleich." else ""))
            add(KatalogAngabe("Lastkraftwagen", "Für 2 Stahl verbindet ein Lkw einen Betrieb außerhalb der Einzugsgebiete mit Faktor 1. Pro Runde kostet das erste Landfeld 1 Diesel. Jede weitere Kante kostet 1 Diesel, zwischen zwei Gebirgsfeldern 3 Diesel."))
            if (typ.frachterLiegeplaetze > 0) {
                add(KatalogAngabe("Frachterliegeplätze", typ.frachterLiegeplaetze.toString()))
            }
        },
    )
}

internal val lastkraftwagen = KatalogEintrag(
    id = "LASTKRAFTWAGEN",
    titel = "Lastkraftwagen",
    suchbegriffe = "Lkw Fuhrpark",
    beschreibung = "Verbindet einen Bahnhof oder Hafen über Land mit einem einzelnen Betrieb außerhalb der Einzugsgebiete. Der Betrieb arbeitet mit Faktor 1.",
    symbol = R.drawable.katalog_lastkraftwagen,
    modell = SpielbrettModellAsset.LASTKRAFTWAGEN,
    rohstoffe = listOf(
        KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", mapOf(Rohstoff.STAHL to Fuhrpark.STAHL_PRO_LKW)),
        KatalogRohstoffe(KatalogRohstoffArt.VARIABEL, "Je Landfeld und Runde", mapOf(Rohstoff.DIESEL to 1)),
    ),
    angaben = listOf(
        KatalogAngabe("Fahrt planen", "Öffne unter Zugplan → Fixkosten einen Bahnhof oder Hafen und wähle den Zielbetrieb. Nach Fahrtende kannst du den Lkw dort erneut einsetzen."),
        KatalogAngabe("Landweg", "Es zählt der günstigste Weg. Das erste Feld kostet 1 Diesel. Jede weitere Kante kostet 1 Diesel, zwischen zwei Gebirgsfeldern 3 Diesel."),
    ),
)

private val infrastruktur = listOf(
    verwaltungsstandort(EckGebaeudeTyp.BAHNHOF, "Bahnhof",
        "Erschließt die umliegenden Wirtschaftsanlagen und bindet sie über das Transportnetz an den Hauptbahnhof an.",
        "Freie Ecke mit einer anliegenden intakten Schiene. Der Mindestabstand zu anderen Verwaltungsgebäuden beträgt drei Kartenkanten."),
    verwaltungsstandort(EckGebaeudeTyp.GROSSBAHNHOF, "Großbahnhof",
        "Erschließt mehr Landfelder und erlaubt mehr Produktionsläufe als ein Bahnhof.",
        "Werte einen eigenen intakten Bahnhof auf.", aufwertung = true),
    verwaltungsstandort(EckGebaeudeTyp.HAUPTBAHNHOF, "Hauptbahnhof",
        "Ausgangspunkt des Aufbaus und Ziel des eigenen Transportnetzes.",
        "Deine erste Renovierung im Goldstandard macht einen Großmarktplatz zur Reichszentrale. Hast du keinen, kannst du einen normalen Marktplatz gegen zusätzliche Baustoffe direkt umbauen."),
    verwaltungsstandort(EckGebaeudeTyp.HAFEN, "Hafen",
        "Verknüpft Land- und Seewege. Für Import und Export brauchst du im Bereich mindestens einen freien, versorgten Hafen am offenen Meer. Jeder solche Hafen zählt einen Hafenpunkt. Binnenhäfen erlauben nur Frachtschiffverbindungen.",
        "An der Ecke müssen mindestens zwei Landfelder und mindestens zwei Wasserfelder jeweils zusammenhängen. Ein freier Frachter kann die Küste ohne Schiene erschließen. Mindestens drei Kartenkanten Abstand zu anderen Verwaltungsgebäuden."),
    verwaltungsstandort(EckGebaeudeTyp.GROSSHAFEN, "Großhafen",
        "Erschließt mehr Landfelder und bietet einen zweiten Frachterliegeplatz. Ein freier, versorgter Großhafen mit Zugang zum offenen Meer zählt zwei Hafenpunkte. Binnenhäfen bleiben vom Außenhandel ausgeschlossen.",
        "Werte einen eigenen intakten Hafen auf.", aufwertung = true),
    KatalogEintrag(
        id = BauteilTyp.EISENBAHNLINIE.name,
        titel = "Schienen",
        beschreibung = "Intakte Schienen verbinden Verwaltungsstandorte und können in beide Richtungen befahren werden.",
        symbol = BauteilTyp.EISENBAHNLINIE.bauteilIconPfadOderNull(),
        modell = SpielbrettModellAsset.fuerBauteil(BauteilTyp.EISENBAHNLINIE),
        rohstoffe = listOf(KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", BauteilTyp.EISENBAHNLINIE.kosten)),
        angaben = listOf(
            KatalogAngabe("Bauplatz", "Freie Kante am eigenen Netz. Ohne Gebäude höchstens zwei Schienenrichtungen."),
            KatalogAngabe("Küstenschienen", "Nach einer Landkante oder Brücke sind wieder zwei Küstenkanten erlaubt."),
            KatalogAngabe("Brücke", "Je eine Landkante an beiden Ufern genügt. Kosten wie eine Schiene. Schiffe können passieren."),
            KatalogAngabe("Blockade", "Feindliche Panzer sperren das Gleis. Ein freier Umweg erhält die Verbindung."),
        ),
    ),
    KatalogEintrag(
        id = BauteilTyp.FRACHTSCHIFF.name,
        titel = "Handelsschiff (Frachtschiff)",
        kurzTitel = "Handelsschiff",
        beschreibung = "Verbindet eigene Häfen und holt Rohöl von Bohrinseln. Ein freier Frachter kann an der Küste einen Hafen ohne Schiene bauen.",
        symbol = BauteilTyp.FRACHTSCHIFF.bauteilIconPfadOderNull(),
        modell = SpielbrettModellAsset.fuerBauteil(BauteilTyp.FRACHTSCHIFF),
        rohstoffe = listOf(KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", BauteilTyp.FRACHTSCHIFF.kosten)),
        angaben = listOf(
            KatalogAngabe("Frachter einsetzen", "Wähle unter Bauen → Frachter & Öl den Heimathafen und dann Frachter einsetzen. Unter Ziele findest du eigene Häfen und Bohrinseln."),
            KatalogAngabe("Hafenbau über See", "Tippe nach Frachter einsetzen auf eine freie Küstenecke. Die Hafenkosten fallen einmal an."),
            KatalogAngabe("Seeweg", "Ein freier Liegeplatz pro Hafen und ein gemeinsamer Wasserweg. Der Frachter bleibt der Route zugeteilt."),
            KatalogAngabe("Betrieb", "Blockade, Zerstörung oder Verlust eines Hafens pausiert die Route. Sind beide Häfen wieder verfügbar, fährt das Schiff weiter."),
        ),
    ),
    wirtschaftseinheit(BauteilTyp.LAGER, "Lagerhalle", "Fasst 80 Rohstoffeinheiten. Zwei zusätzliche Stockwerke erhöhen die Kapazität auf 120 und 160. Ein erreichbarer Bahnhof oder Hafen verbindet das Lager mit dem Reich."),
    lastkraftwagen,
)

internal enum class KatalogTruppe { RITTER, PANZER, KRIEGSSCHIFF }

internal val KatalogEintrag.truppentyp: KatalogTruppe?
    get() = KatalogTruppe.entries.find { it.name == id }

private val kampf = KatalogAngabe("Kampf", "Treffen im Krieg zwei feindliche Gruppen desselben Typs auf einer Kante aufeinander, entscheiden die Truppengrößen über Sieg und Verluste. Bei Gleichstand verlieren beide Seiten alle Einheiten. Sonst verliert die kleinere Gruppe alle Einheiten. Bei einer Einheit Vorsprung bleibt der größeren Gruppe eine Einheit, bei zwei bleiben ihr drei. Ab drei Einheiten Vorsprung bleibt die ganze Gruppe erhalten.")

private val panzer = KriegsEinheitTyp.PANZER
private val kriegsschiff = KriegsEinheitTyp.KRIEGSSCHIFF

internal val pyromanenAbfangen = KatalogAngabe("Abfangen",
    "Tippe einen fremden Pyromanen an und wähle „Abfangen“. Ohne Eskorte kann ihn ein Ritter auch im Frieden abfangen. " +
        "Der Marsch kostet 1 Nahrung je Ritter und Kante. Vor Ort ist der Zugriff kostenlos. " +
        "Der Pyromane verschwindet vom Brett und beide Reiche erhalten eine Meldung. Pyromanen von Verbündeten kannst du nicht abfangen.")

internal val pyromanenEskorte = KatalogAngabe("Eskorte",
    "Ritter und Panzer an derselben Ecke schützen den Pyromanen, wenn sie zu seinem Reich gehören oder ihm im Bündnisfall beistehen würden. " +
        "Gegen eine Ritterwache brauchst du genügend Ritter. Im Frieden musst du „Krieg erklären und abfangen“ bestätigen. " +
        "Gegen einen Panzer kommen Ritter nicht an.")

private val militaer = listOf(
    KatalogEintrag(
        id = "PYROMANE",
        titel = "Pyromane",
        beschreibung = "Wähle im Standortring den Pyromanen. Ziehe ihn an eine Feldecke und wähle am Ziel „Brand legen“. Im Rohstoffstandard brennt nur der gewählte Betrieb. Ab dem Goldstandard brennen bis zu sechs Feldgebäude an dieser Ecke. Eigene, verbündete und bewachte Gebäude bleiben verschont. Du siehst alle Ziele vor dem Bestätigen.",
        angaben = listOf(
            KatalogAngabe("Fahrwege", "Nur auf deinen eigenen aktiven Kutschen- und Segelbootwegen reist der Pyromane kostenlos. Für jede andere begehbare Kante braucht er 1 Nahrung."),
            pyromanenAbfangen,
            pyromanenEskorte,
            KatalogAngabe("Provokation", "Du kannst auch im Frieden Feuer legen. Der Einsatz verbraucht den Pyromanen und verrät den betroffenen Reichen deinen Namen. Jedes entscheidet selbst, ob es dir den Krieg erklärt. Auch Bots legen Brände. Je nach Profil suchen sie nach einem Angriff Schutz, boykottieren den Handel oder erklären Krieg.")),
        historisch = true,
        symbol = R.drawable.katalog_pyromane,
        modell = SpielbrettModellAsset.PYROMANE,
        suchbegriffe = "Rohstoffstandard Industrialisierung Goldstandard Fiatstandard Feuer Brandstiftung Provokation",
        rohstoffe = listOf(
            KatalogRohstoffe(KatalogRohstoffArt.BAU, "Aufstellen", Fahrzeug.PYROMANE.truppenkosten),
            KatalogRohstoffe(KatalogRohstoffArt.VARIABEL, "Je Kante außerhalb der Fahrwege", mapOf(Rohstoff.NAHRUNG to 1)),
        ),
    ),
    KatalogEintrag(
        id = panzer.name,
        titel = "Panzer",
        beschreibung = "Bewegt sich im Zug von Kante zu Kante an Land. Besetzt er im Krieg eine gegnerische Schiene, unterbricht er dort den Transport.",
        symbol = R.drawable.katalog_panzer,
        modell = SpielbrettModellAsset.PANZER,
        rohstoffe = listOf(
            KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", panzer.bauKosten()),
            KatalogRohstoffe(KatalogRohstoffArt.VARIABEL, "Treibstoff je Kante im übrigen Gelände",
                mapOf(panzer.bewegungsRohstoff to panzer.grundkostenJeKante())),
        ),
        angaben = listOf(
            KatalogAngabe("Bauplatz", "Intakte Schiene an einem eigenen intakten Bahnhof, Großbahnhof oder Hauptbahnhof."),
            KatalogAngabe("Diesel je Zielkante",
                "${panzer.grundkostenJeKante(intakteSchiene = true)} auf intakten Schienen, ${panzer.grundkostenJeKante()} im übrigen Gelände, ${panzer.grundkostenJeKante(amGebirge = true)} am Gebirge."),
            KatalogAngabe("Schienenbrücken", "Panzer können intakte Schienenbrücken über Wasser zum normalen Schienentarif befahren."),
            KatalogAngabe("Transport per Frachter",
                "Wähle eine Landkante am Zielhafen oder dahinter. Zwischen eigenen offenen Häfen folgt die Gruppe der Frachtroute und verbraucht je Seekante ${kriegsschiff.grundkostenJeKante()} Schweröl. An Land gilt wieder der Dieseltarif."),
            KatalogAngabe("Gruppenbewegung",
                "Auf jeder gemeinsam befahrenen Kante kostet der erste Panzer den Grundpreis. Jeder weitere kostet einen Diesel weniger als der Grundpreis. Zwei Panzer im Gelände kosten zusammen ${gruppenBewegungsKosten(2, panzer.grundkostenJeKante())} Diesel."),
            kampf,
        ),
    ),
    KatalogEintrag(
        id = kriegsschiff.name,
        titel = "Kriegsschiff",
        beschreibung = "Bewegt sich im Zug auf Seekanten und sperrt im Krieg gegnerische Hafenzugänge an seiner Kante. Es kann auch Ölabholungen blockieren oder Rohöl von einer benachbarten feindlichen Bohrinsel erbeuten.",
        symbol = R.drawable.katalog_kriegsschiff,
        modell = SpielbrettModellAsset.KRIEGSSCHIFF,
        rohstoffe = listOf(
            KatalogRohstoffe(KatalogRohstoffArt.BAU, "Baukosten", kriegsschiff.bauKosten()),
            KatalogRohstoffe(KatalogRohstoffArt.VARIABEL, "Treibstoff je Seekante",
                mapOf(kriegsschiff.bewegungsRohstoff to kriegsschiff.grundkostenJeKante())),
        ),
        angaben = listOf(
            KatalogAngabe("Bauplatz", "Seekante an einem eigenen intakten Hafen oder Großhafen."),
            KatalogAngabe("Schweröl je Zielkante", "${kriegsschiff.grundkostenJeKante()} je einzeln bewegtem Schiff. Eine gemeinsam bewegte Gruppe zahlt insgesamt ${gruppenBewegungsKosten(2, kriegsschiff.grundkostenJeKante())} Schweröl pro Seekante."),
            kampf,
        ),
    ),
    KatalogEintrag(
        id = "BELAGERUNG",
        titel = "Belagerung",
        beschreibung = "Für eine Belagerung müssen feindliche Panzer direkt am Standort jede Schiene besetzen, die zu einem anderen Bahnhof führt. Auch fremde Bahnhöfe zählen. Ein Gleis ins Leere hebt die Belagerung nicht auf.",
        piktogramm = KatalogPiktogramm.BELAGERUNG,
        angaben = listOf(
            KatalogAngabe("Ohne Bahnhofsverbindung", "Ein feindlicher Panzer auf einer beliebigen Kante direkt an der Standortecke genügt, auch ohne Schiene."),
            KatalogAngabe("Versorgung", "Der Standort erhält keine laufende Versorgung oder normale Auszahlung. Sein rechnerischer Abbauertrag wird je voller Runde gesammelt."),
            KatalogAngabe("Volle Runden",
                "Bahnhof und Hafen ${EckGebaeudeTyp.BAHNHOF.belagerungsRunden} · Großbahnhof und Großhafen ${EckGebaeudeTyp.GROSSBAHNHOF.belagerungsRunden} · Hauptbahnhof ${EckGebaeudeTyp.HAUPTBAHNHOF.belagerungsRunden}"),
            KatalogAngabe("Auflösung", "Eine freie Zufahrt zu einem anderen Bahnhof beendet die Belagerung sofort. Eine Plünderung verlängert die Belagerung um eine volle Runde. Bei Erfolg werden Bahnhöfe und Häfen beider Größen zu Ruinen."),
            KatalogAngabe("Belagerungsbestand", "Bei Erfolg erhält ihn der Spieler mit den meisten beteiligten Panzern. Bei Gleichstand behält der bisher Führende den Vorrang."),
            KatalogAngabe("Friedensangebot", "Der führende Belagerer kann den Vertrag in der Siegesmeldung anbieten. Alle Beteiligten müssen unterzeichnen. Bei Ablehnung geht der Krieg weiter."),
            KatalogAngabe("Hauptbahnhof", "Gebäude, Besitzer und Vorräte bleiben erhalten. Nur die gesammelten Erträge gehen an den Belagerer. Der Sieg über eine Hauptpartei beendet den Krieg. Sie übernimmt die Schulden der gesamten Siegerseite. Die Unterschriften bestätigen das Ergebnis."),
            KatalogAngabe("Alliierte", "Bei militärischer Niederlage oder Kapitulation scheidet ein Alliierter ohne Reparationen aus. Er kann dieser Seite desselben Krieges nach 15 Runden erneut beitreten."),
        ),
        szenario = KatalogSzenario.BELAGERUNG,
    ),
    KatalogEintrag(
        id = "WIRTSCHAFTSTRENNUNG",
        titel = "Wirtschaftstrennung",
        kurzTitel = "Zonentrennung",
        beschreibung = "Verliert eine intakte Zone alle nutzbaren Wege zum Hauptbahnhof, wirtschaftet sie in Partien mit Zonenwirtschaft aus ihrem eigenen Lager. Ein nutzbarer Umweg hält sie angeschlossen.",
        piktogramm = KatalogPiktogramm.TRENNUNG,
        angaben = listOf(
            KatalogAngabe("Örtlicher Betrieb", "Die Zone deckt den Bedarf aus ihrem Ertrag und ihrem lokalen Lager. Ist ihr Verwaltungsstandort versorgt, kann sie mit eigenen Beständen weiterverarbeiten."),
            KatalogAngabe("Wiederanschluss", "Sobald die Verbindung steht, sind die Bestände beider Bereiche gemeinsam nutzbar."),
        ),
        szenario = KatalogSzenario.WIRTSCHAFTSTRENNUNG,
    ),
)

private val rohstoffBeschreibungen = mapOf(
    Rohstoff.NAHRUNG to "Bäckerei, Brauerei und Metzgerei versorgen die Verwaltungsstandorte im Zug.",
    Rohstoff.GETREIDE to "Ackerbau liefert Getreide. Die Windmühle mahlt es zu Mehl. Die Brauerei erzeugt aus zwei Getreide eine Nahrung.",
    Rohstoff.MEHL to "Die Windmühle mahlt 1 Getreide zu 2 Mehl. Die Bäckerei macht daraus 3 Nahrung.",
    Rohstoff.FLEISCH to "Viehhof und Viehzucht liefern Fleisch. Die Metzgerei verarbeitet ein Fleisch zu einer Nahrung.",
    Rohstoff.WOLLE to "Viehhof und Viehzucht liefern Wolle für Netze, Segelboote und Ritter.",
    Rohstoff.FISCH to "Fischer und Fischzucht benötigen Netze aus Wolle. Die Metzgerei verarbeitet einen Fisch zu einer Nahrung.",
    Rohstoff.LEHM to "Lehmminen fördern Lehm aus einem Vorkommen. Ziegelwerke verarbeiten ihn zu Ziegeln.",
    Rohstoff.ZIEGEL to "Ziegelwerke stellen Ziegel aus Lehm her. Ziegel werden für Gebäude und Infrastruktur benötigt.",
    Rohstoff.STAMM to "Der Förster liefert Baumstämme aus dem Wald. Der Schreiner sägt aus jedem Baumstamm zwei Bretter.",
    Rohstoff.BRETTER to "Der Schreiner macht aus einem Baumstamm zwei Bretter. Sie werden für Gebäude, Aufwertungen und Schienen benötigt.",
    Rohstoff.ROHOEL to "Bohrtürme und Bohrinseln fördern Rohöl. Raffinerien verarbeiten es zu Diesel und Schweröl.",
    Rohstoff.SCHWEROEL to "Raffinerien und Synthetik-Raffinerien erzeugen Schweröl. Kriegsschiffe und Frachter mit Panzern an Bord verbrauchen Schweröl.",
    Rohstoff.DIESEL to "Raffinerien und Synthetik-Raffinerien erzeugen Diesel. Dieselloks, Lastkraftwagen und Panzer verbrauchen Diesel.",
    Rohstoff.KOHLE to "Kohleminen und Synthetik-Kohlewerke liefern Kohle für die Versorgung und die Verarbeitung in Stahlwerken und Synthetik-Raffinerien.",
    Rohstoff.GOLD to "Gold wird in ganzen Kilogramm gefördert. Im Goldstandard ist ein Kilogramm gegen eine Goldmark einlösbar. Im Fiatstandard gilt der Markpreis.",
    Rohstoff.STAHL to "Stahlwerke erzeugen Stahl aus Eisen und Kohle. Stahl wird für Infrastruktur und Einheiten benötigt.",
    Rohstoff.EISEN to "Eisenminen gewinnen Eisen aus Eisenerz. Stahlwerke verarbeiten es zusammen mit Kohle zu Stahl.",
)

private val rohstoffe = Rohstoff.entries.map { rohstoff ->
    KatalogEintrag(
        id = rohstoff.name,
        titel = rohstoff.zuRohstoffe().str.replaceFirstChar(Char::uppercase),
        beschreibung = rohstoffBeschreibungen.getValue(rohstoff),
        symbol = rohstoff.rohstoffIconPfad(),
        modell = SpielbrettModellAsset.fuerRohstoff(rohstoff),
    )
}

internal fun KatalogBereich.eintraege(): List<KatalogEintrag> = when (this) {
    KatalogBereich.WIRTSCHAFT -> wirtschaft
    KatalogBereich.INFRASTRUKTUR -> infrastruktur
    KatalogBereich.MILITAER -> militaer
    KatalogBereich.ROHSTOFFE -> rohstoffe
}

internal val wirtschaftsuebersicht = KatalogEintrag(
    id = "WIRTSCHAFTSUEBERSICHT",
    titel = "Wirtschaftsgraph",
    suchbegriffe = "Wirtschaftsübersicht Primitiv Industriell Währungsstandard Rohstoffstandard Goldstandard Fiatstandard",
    beschreibung = "Produktionsketten für Rohstoffe, Erzeugung, Verarbeitung und laufende Versorgung",
    piktogramm = KatalogPiktogramm.UEBERSICHT,
)

internal val muenzpraeger = KatalogEintrag(
    id = "MUENZPRAEGER",
    titel = "Münzpräger",
    historisch = true,
    symbol = R.drawable.katalog_muenzpraeger,
    modell = SpielbrettModellAsset.MUENZPRAEGER,
    beschreibung = "Im Goldstandard nutzen alle Reiche denselben Münzpräger. Unter Finanzen gibst du Gold ab und erhältst Goldmark. Die erste Prägung enthält 1 kg Feingold je Goldmark.",
    suchbegriffe = "Goldstandard Goldmark Feingold Prägung Geldbeutel Münzen Zentralbank",
    angaben = listOf(
        KatalogAngabe("Feingehalt", "Steigt der Preis des Warenkorbs, kann der Münzpräger aus demselben Gold mehr Münzen prägen. Frühere Prägungen behalten ihren Goldgehalt."),
        KatalogAngabe("Neue Prägung", "Bei einem Feingehalt von 50 % ergibt 1 kg Gold zwei Goldmark. Mit Kipper & Wigger kannst du eine alte Goldmark aus reinem Gold einschmelzen und daraus zwei neue prägen lassen."),
        KatalogAngabe("Wechsel zum Fiatstandard", "Liegt am Rundenende mindestens die Hälfte des geförderten Goldes im Ausland, wird der Münzpräger zur Zentralbank. Eine Goldmark entspricht dann einer Mark."),
    ),
)

internal val zentralbank = KatalogEintrag(
    id = "ZENTRALBANK",
    titel = "Zentralbank",
    symbol = R.drawable.katalog_zentralbank,
    modell = SpielbrettModellAsset.ZENTRALBANK,
    beschreibung = "Marktpreis, Warenkorb, Preisinflation und Leitzins",
    suchbegriffe = "Preisänderung Gewichte Skalarprodukt Durchschnitt Inflationsziel Zinsstufen Mark Bretter Stahl",
)

internal val instandhaltung = KatalogEintrag(
    id = "INSTANDHALTUNG",
    titel = "Instandhaltung",
    piktogramm = KatalogPiktogramm.INSTANDHALTUNG,
    beschreibung = "Zugplan, Fixkosten und Eigenversorgung",
    suchbegriffe = "Standort aussetzen Bedarf Ertrag Verarbeitung Ungeplant Gruppieren Zahlungen Rückabwicklungsvertrag Belagerung",
)

internal val banken = listOf(muenzpraeger, zentralbank)
internal val zentralbankSeite = KatalogSeite(KatalogZiel(KatalogBereich.WIRTSCHAFT, muenzpraeger),
    KatalogZiel(KatalogBereich.WIRTSCHAFT, zentralbank))

internal fun KatalogBereich.artikel(): List<KatalogEintrag> = katalogSeiten
    .filter { it.bereich == this && it.grund.eintrag !in banken }
    .flatMap { seite -> seite.ziele.map { it.eintrag } }

internal data class KatalogZiel(val bereich: KatalogBereich, val eintrag: KatalogEintrag)

internal val KatalogZiel.standort: EckGebaeudeTyp?
    get() = EckGebaeudeTyp.entries.firstOrNull { bereich == KatalogBereich.INFRASTRUKTUR && it.name == eintrag.id }


/** Katalogziele bleiben einzeln verlinkbar, auch wenn sie sich ein Leseblatt teilen. */
internal class KatalogSeite(val grund: KatalogZiel, val zweitesZiel: KatalogZiel? = null) {
    val ziele = listOfNotNull(grund, zweitesZiel)
    val id = grund.eintrag.id
    val bereich = grund.bereich
}

internal data class KatalogTreffer(val seite: KatalogSeite, val einstieg: KatalogZiel)

private val katalogSeiten = KatalogBereich.entries.flatMap { it.kapitelseiten() } +
    zentralbankSeite

internal fun katalogTreffer(suche: String): List<KatalogTreffer> {
    val begriff = suche.trim()
    if (begriff.isEmpty()) return katalogSeiten.map { KatalogTreffer(it, it.grund) }
    // Bei zwei passenden Abschnitten bestimmt der beste Treffer den Einstieg.
    return katalogSeiten.flatMap { seite ->
        seite.ziele.filter { it.eintrag.passtZu(begriff) }.map { KatalogTreffer(seite, it) }
    }.sortedBy {
        val titel = it.einstieg.eintrag.titel
        when {
            titel.equals(begriff, ignoreCase = true) -> 0
            it.einstieg.istGeschaeftsbank && titel.contains(begriff, ignoreCase = true) -> 1
            titel.contains(begriff, ignoreCase = true) -> 2
            else -> 3
        }
    }.distinctBy { it.seite }
}

private val gebaeudeKatalogziele = listOf(KatalogBereich.WIRTSCHAFT, KatalogBereich.INFRASTRUKTUR)
    .flatMap { bereich -> bereich.artikel().filter { it.modell != null }.map { KatalogZiel(bereich, it) } }
    .sortedBy { it.eintrag.historisch }

internal val BauteilTyp.katalogTitel: String
    get() = gebaeudeKatalogziele.first { it.eintrag.id == name }.eintrag.titel

internal fun gebaeudeKatalogziel(modell: SpielbrettModellAsset?, name: String): KatalogZiel? =
    gebaeudeKatalogziele.firstOrNull {
        it.eintrag.modell == modell && it.eintrag.titel.equals(name, ignoreCase = true)
    } ?: gebaeudeKatalogziele.firstOrNull { it.eintrag.modell == modell }
        ?: gebaeudeKatalogziele.firstOrNull { it.eintrag.titel.equals(name, ignoreCase = true) }

internal data class KatalogGraph(
    val verbrauch: List<KatalogZiel> = emptyList(),
    val ertrag: List<KatalogZiel> = emptyList(),
    val produzenten: List<KatalogZiel> = emptyList(),
    val nutzer: List<KatalogZiel> = emptyList(),
)

internal data class KatalogKnotenGruppe(val ziele: List<KatalogZiel>, val titel: String = ziele.first().eintrag.kurzTitel) {
    val gemeinsam = ziele.distinct()
}

internal fun List<KatalogZiel>.alsKnotengruppen(mitte: KatalogZiel): List<KatalogKnotenGruppe> {
    val ids = map { it.eintrag.id }.toSet()
    val gruppen = buildMap {
        val bahnhoefe = setOf(EckGebaeudeTyp.BAHNHOF.name, EckGebaeudeTyp.GROSSBAHNHOF.name)
        put("Bahnhöfe", if (mitte.eintrag.id == Rohstoff.NAHRUNG.name) bahnhoefe + EckGebaeudeTyp.HAUPTBAHNHOF.name else bahnhoefe)
        put("Häfen", setOf(EckGebaeudeTyp.HAFEN.name, EckGebaeudeTyp.GROSSHAFEN.name))
        if (mitte.eintrag.id == Rohstoff.STAHL.name) {
            put("Schienen & Panzer", setOf(BauteilTyp.EISENBAHNLINIE.name, panzer.name))
            put("Schiffe", setOf(BauteilTyp.FRACHTSCHIFF.name, kriegsschiff.name))
        }
    }.filterValues { mitte.eintrag.id !in it && ids.containsAll(it) }
    return groupBy { ziel -> gruppen.entries.firstOrNull { ziel.eintrag.id in it.value }?.key ?: ziel.eintrag.id }
        .map { (gruppe, ziele) ->
            val titel = if (gruppe in gruppen) gruppe else ziele.first().eintrag.kurzTitel
            KatalogKnotenGruppe(ziele, titel)
        }
}

internal enum class KatalogGraphArt(
    val titel: String,
    val verbrauchArt: KatalogRohstoffArt? = null,
    val produktionsArt: KatalogRohstoffArt? = null,
) {
    BAUKOSTEN("Baukosten", KatalogRohstoffArt.BAU),
    WIRTSCHAFTSABLAUF("Wirtschaftsablauf"),
    NUTZUNGSKOSTEN("Nutzungskosten"),
    FIXKOSTEN("Fixkosten", KatalogRohstoffArt.FIX, KatalogRohstoffArt.FIXER_ERTRAG),
    VARIABLE_KOSTEN("Variable Kosten", KatalogRohstoffArt.VARIABEL, KatalogRohstoffArt.VARIABLER_ERTRAG),
}

internal val KatalogZiel.istGeschaeftsbank: Boolean get() = eintrag.id == BauteilTyp.GESCHAEFTSBANK.name

internal data class KatalogGraphAbschnitt(
    val id: String,
    val titel: String,
    val graph: KatalogGraph,
    val hinweis: String? = null,
)

internal fun KatalogZiel.graphAbschnitte(): List<KatalogGraphAbschnitt> {
    fun abschnitt(art: KatalogGraphArt) = KatalogGraphAbschnitt(art.name, art.titel, graph(art))

    val bau = KatalogGraphArt.BAUKOSTEN
    val wirtschaft = KatalogGraphArt.WIRTSCHAFTSABLAUF
    val nutzung = KatalogGraphArt.NUTZUNGSKOSTEN
    return when {
        bereich == KatalogBereich.ROHSTOFFE ->
            listOf(KatalogGraphArt.FIXKOSTEN, KatalogGraphArt.VARIABLE_KOSTEN, bau).map(::abschnitt)
        eintrag.id == BauteilTyp.METZGER.name -> listOf(abschnitt(bau)) + graph(wirtschaft).verbrauch.map { zutat ->
            KatalogGraphAbschnitt(zutat.eintrag.id, "${zutat.eintrag.titel} zu Nahrung",
                graph(wirtschaft).copy(verbrauch = listOf(zutat)))
        }
        istGeschaeftsbank -> listOf(abschnitt(bau)) + KatalogBankPhase.entries.map { phase ->
            KatalogGraphAbschnitt(phase.name, "${wirtschaft.titel} · ${phase.titel}", graph(wirtschaft, bankPhase = phase),
                phase.hinweis)
        }
        eintrag.id == "RITTER" -> listOf(abschnitt(bau).copy(titel = "Aufstellung je Ritter"),
            abschnitt(nutzung).copy(titel = "Marsch je Ritter und Kante"))
        eintrag == lastkraftwagen -> listOf(abschnitt(bau), abschnitt(nutzung).copy(titel = "Verbrauch je Landfeld und Runde"))
        eintrag.id == panzer.name -> listOf(abschnitt(bau)) + KatalogPanzerGelaende.entries.map { gelaende ->
            KatalogGraphAbschnitt(gelaende.name, "${nutzung.titel} · ${gelaende.titel}", graph(nutzung, gelaende = gelaende))
        }
        bereich == KatalogBereich.MILITAER -> listOf(abschnitt(bau), abschnitt(nutzung))
        else -> listOf(abschnitt(bau), abschnitt(wirtschaft))
    }.filter { (_, _, graph) ->
        graph.produzenten.isNotEmpty() || graph.nutzer.isNotEmpty() ||
            graph.verbrauch.isNotEmpty() || graph.ertrag.isNotEmpty()
    }
}

internal enum class KatalogBankPhase(val titel: String, val hinweis: String) {
    AUSGABE("Ausgabe", "Der Spieler verkauft seine Anleihe an die Geschäftsbank. Die Geschäftsbank zahlt ihm das Sondervermögen in Mark aus."),
    ZINS("Zins", "In jeder Zinsrunde zahlt der Spieler der Geschäftsbank das vereinbarte Unvermögen. Die erste Zahlung ist in der Runde nach der Ausgabe fällig. Bei vorzeitiger Tilgung entfallen die künftigen Zinsen."),
    TILGUNG("Tilgung", "Bei Fälligkeit zahlt der Spieler der Geschäftsbank das Sondervermögen zurück. Die Anleihe erlischt und der Halteslot wird frei."),
    NEUVERSCHULDUNG("Neuverschuldung", "Das Sondervermögen der neuen Anleihe wird automatisch mit der Restschuld verrechnet. Ein Überschuss fließt ins Eigenkapital. Bei einem kleineren Betrag zahlt der Spieler die Differenz als Teiltilgung aus dem Eigenkapital."),
}

internal enum class KatalogPanzerGelaende(val titel: String, val diesel: Int) {
    SCHIENE("Intakte Schiene", panzer.grundkostenJeKante(intakteSchiene = true)),
    GELAENDE("Übriges Gelände", panzer.grundkostenJeKante()),
    GEBIRGE("Gebirge", panzer.grundkostenJeKante(amGebirge = true)),
}

private val mark = KatalogZiel(KatalogBereich.WIRTSCHAFT, KatalogEintrag(
    id = "MARK", titel = "Mark", beschreibung = "",
    piktogramm = KatalogPiktogramm.MARK, modell = SpielbrettModellAsset.KATALOG_MARK, verlinkbar = false,
))

private val anleihe = KatalogZiel(KatalogBereich.WIRTSCHAFT, KatalogEintrag(
    id = "ANLEIHE", titel = "Anleihe", beschreibung = "",
    piktogramm = KatalogPiktogramm.ANLEIHE, modell = SpielbrettModellAsset.KATALOG_ANLEIHE, verlinkbar = false,
))

private val erloscheneAnleihe = anleihe.copy(eintrag = anleihe.eintrag.copy(
    id = "ANLEIHE_ERLOSCHEN", titel = "Anleihe erlischt", kurzTitel = "Anleihe erlischt",
))

internal val rohstoffZiele = rohstoffe.associate { Rohstoff.valueOf(it.id) to KatalogZiel(KatalogBereich.ROHSTOFFE, it) }

internal fun KatalogZiel.graph(
    art: KatalogGraphArt,
    bankPhase: KatalogBankPhase = KatalogBankPhase.AUSGABE,
    gelaende: KatalogPanzerGelaende = KatalogPanzerGelaende.GELAENDE,
): KatalogGraph {
    if (bereich == KatalogBereich.ROHSTOFFE) {
        val rohstoff = Rohstoff.valueOf(eintrag.id)
        val produzenten = mutableListOf<KatalogZiel>()
        val nutzer = mutableListOf<KatalogZiel>()
        for (option in KatalogBereich.entries.filter { it != KatalogBereich.ROHSTOFFE }) {
            for (kandidat in option.eintraege()) {
                val rohstoffGruppen = kandidat.rohstoffe.filter { it.mengen.getOrDefault(rohstoff, 0) > 0 }
                if (rohstoffGruppen.any { it.art == art.produktionsArt }) produzenten += KatalogZiel(option, kandidat)
                if (rohstoffGruppen.any { it.art == art.verbrauchArt }) nutzer += KatalogZiel(option, kandidat)
            }
        }
        return KatalogGraph(produzenten = produzenten, nutzer = nutzer)
    }

    fun knoten(vararg arten: KatalogRohstoffArt) = eintrag.rohstoffe.filter { it.art in arten }.flatMap { gruppe ->
        gruppe.mengen.flatMap { (rohstoff, menge) -> List(menge) { rohstoffZiele.getValue(rohstoff) } }
    }
    if (art == KatalogGraphArt.BAUKOSTEN) return KatalogGraph(verbrauch = knoten(KatalogRohstoffArt.BAU))
    if (istGeschaeftsbank) {
        return when (bankPhase) {
            KatalogBankPhase.AUSGABE -> KatalogGraph(verbrauch = listOf(anleihe), ertrag = listOf(mark))
            KatalogBankPhase.ZINS -> KatalogGraph(verbrauch = listOf(mark), ertrag = listOf(this))
            KatalogBankPhase.TILGUNG -> KatalogGraph(verbrauch = listOf(mark), ertrag = listOf(erloscheneAnleihe))
            KatalogBankPhase.NEUVERSCHULDUNG -> KatalogGraph(verbrauch = listOf(anleihe), ertrag = listOf(
                anleihe.copy(eintrag = anleihe.eintrag.copy(titel = "Neue Anleihe", kurzTitel = "Neue Anleihe")),
            ))
        }
    }
    if (eintrag.id == panzer.name) {
        return KatalogGraph(verbrauch = List(gelaende.diesel) { rohstoffZiele.getValue(panzer.bewegungsRohstoff) })
    }
    return KatalogGraph(
        verbrauch = knoten(KatalogRohstoffArt.FIX, KatalogRohstoffArt.VARIABEL),
        ertrag = knoten(KatalogRohstoffArt.FIXER_ERTRAG, KatalogRohstoffArt.VARIABLER_ERTRAG),
    )
}

internal fun KatalogEintrag.passtZu(suche: String): Boolean {
    val begriff = suche.trim()
    return begriff.isEmpty() || titel.contains(begriff, ignoreCase = true) ||
        beschreibung.contains(begriff, ignoreCase = true) ||
        suchbegriffe.contains(begriff, ignoreCase = true) ||
        angaben.any { it.titel.contains(begriff, true) || it.text.contains(begriff, true) }
}
