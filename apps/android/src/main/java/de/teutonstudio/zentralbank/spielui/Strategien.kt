package de.teutonstudio.zentralbank.spielui

import androidx.annotation.DrawableRes
import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.modell.EckGebaeudeTyp

internal data class Strategieschritt(@param:DrawableRes val bild: Int, val titel: String, val text: String)
internal data class Strategievergleich(val frage: String, val faelle: List<Pair<String, String>>)

internal enum class Strategie(
    val gruppe: String,
    val titel: String,
    val frage: String,
    val antwort: String,
    val schritte: List<Strategieschritt>,
    val tipp: String,
    val vergleich: Strategievergleich? = null,
) {
    BAUFOLGE(
        "Aufbau und Versorgung", "Die richtige Baufolge",
        "Förster oder Schreiner zuerst?",
        "Fehlen dir Stämme und reichen die Baustoffe nur für einen Betrieb, bau zuerst den Förster. So kannst du schon in der nächsten Runde Bretter herstellen.",
        listOf(
            Strategieschritt(R.drawable.wirtschaftseinheit_foerster, "Diese Runde · Für Nachschub sorgen",
                "Ertragsgebäude liefern erst ab der nächsten Runde. Setze den Förster deshalb jetzt auf ein Waldfeld am Marktplatz. Dasselbe gilt für den Ackerbau auf der Ebene und die Lehmgrube am Vorkommen."),
            Strategieschritt(R.drawable.wirtschaftseinheit_schreiner, "Nächste Runde · Sofort verarbeiten",
                "Verarbeitende Betriebe können schon in ihrer Baurunde arbeiten. Baue jetzt den Schreiner am versorgten Standort. Aus einem Stamm, der nach den Fixkosten übrig bleibt, macht er sofort zwei Bretter. In umgekehrter Reihenfolge wartest du eine Runde länger."),
            Strategieschritt(R.drawable.wirtschaftseinheit_ziegelbrenner, "Wenn schon Rohstoffe da sind",
                "Liegt etwa Lehm ungenutzt im Lager, kann sich das Ziegelwerk sofort lohnen. Prüfe im Zugplan unter „Verarbeitung“, ob dein bisheriges Ziegelwerk noch einen Lauf frei hat."),
        ),
        "Der Fischer ist eine Ausnahme. Auch mit Wolle fängt er erst in der Runde nach dem Bau Fisch.",
    ),
    BONUS(
        "Aufbau und Versorgung", "Im selben Zug weiterbauen",
        "Wie werden aus zwei Brettern drei Gebäude?",
        "Baue einen Schreiner auf einem freien Bonusfeld im inneren Ring. Dort schafft er zwei Läufe. Mit zwei freien Stämmen liefert er vier Bretter für zwei weitere Holzbauten.",
        listOf(
            Strategieschritt(R.drawable.wirtschaftseinheit_schreiner, "Den ersten Bau bezahlen",
                "Am versorgten Marktplatz hast du 2 Bretter und 3 Ziegel. Der Schreiner kostet 2 Bretter und 1 Ziegel. Seine eigenen Bretter kannst du erst für die nächsten Bauten einplanen."),
            Strategieschritt(R.drawable.rohstoff_bretter, "Die neuen Bretter einsetzen",
                "Prüfe „Verplanbar“ im Bauring. Für je 2 Bretter und 1 Ziegel kannst du einen weiteren Betrieb bauen. Nach zwei Läufen reicht es für einen Ackerbau auf der Ebene und einen Förster im Wald."),
        ),
        "Der Ringbonus erhöht die Zahl der Läufe. Pro Lauf bleibt es bei zwei Brettern je Stamm. Fehlen Ziegel, prüfe zuerst deinen Lehmvorrat und das Ziegelwerk.",
    ),
    VERSORGUNG(
        "Aufbau und Versorgung", "Den Marktplatz versorgen",
        "Welche Felder hältst du bei der Gründung frei?",
        "Suche für den ersten Marktplatz nach Wald, Ebene und Lehm im inneren Ring. Belege die seltenen Felder zuerst mit den Betrieben, die genau dieses Gelände brauchen.",
        listOf(
            Strategieschritt(R.drawable.katalog_marktplatz, "Ein Stamm für den Markt",
                "Ein Förster im äußeren Ring liefert einen Stamm. So viel verbraucht der Marktplatz selbst. Innen liefert er zwei und der Schreiner kann den zweiten verarbeiten."),
            Strategieschritt(R.drawable.wirtschaftseinheit_feld, "Zwei Getreide für die Brauerei",
                "Im inneren Ring deckt ein Ackerbau mit zwei Getreide genau einen Braulauf. Die Brauerei kann deshalb außen stehen. Ihre eine Nahrung reicht für den Marktplatz."),
            Strategieschritt(R.drawable.katalog_steg, "Vor dem nächsten Steg",
                "Ein neuer Steg kostet zwei Bretter und braucht ab der Folgerunde zwei Stämme je Zug. Prüfe unter „Zugplan → Fixkosten“, wie viele Stämme danach für deine Schreiner bleiben."),
        ),
        "Vergleiche unter „Reich → Ertragsringe → Saldo je Standort“ die Überschüsse. Ein Vorrat am anderen Ende des Reichs hilft erst, wenn die Waren den Standort erreichen.",
    ),
    LAGER(
        "Aufbau und Versorgung", "Trotz voller Lager bauen",
        "Brauchst du wirklich eine Lagerhütte?",
        "Prüfe zuerst, welche Waren am Zugende übrig bleiben. Was du noch im selben Zug verarbeitest oder verbaust, braucht dann keinen Lagerplatz.",
        listOf(
            Strategieschritt(R.drawable.katalog_lagerhuette, "Platz durch Bauen schaffen",
                "Ein Schreiner kann auch bei vollem Lager einen Stamm zu zwei Brettern verarbeiten. Verbaust du beide Bretter und einen Ziegel gleich wieder, werden sogar zwei Plätze frei."),
            Strategieschritt(R.drawable.wirtschaftseinheit_metzger, "Nebenprodukte mitrechnen",
                "Aus dem Viehhof kommen Fleisch und Wolle. Verarbeitet der Metzger das Fleisch und verbraucht der Markt die Nahrung, brauchst du immer noch Platz für die Wolle."),
            Strategieschritt(R.drawable.katalog_kutsche, "Den Engpass vor Ort lösen",
                "Prüfe das betroffene Lagernetz im Zugplan. Verbinde es mit einem Standort mit freien Plätzen, schließe einen Handel ab oder baue eine Lagerhütte."),
        ),
        "Ein offenes Angebot räumt das Lager noch nicht. Erst wenn die Ware geliefert ist, kannst du mit dem freien Platz rechnen.",
    ),
    ERSCHLIESSUNG(
        "Ritter und Verteidigung", "Mit Rittern Land erschließen",
        "Wie erreicht eine Kutsche mehrere Betriebe?",
        "Stell einen Ritter an die gemeinsame Ecke deiner Außenbetriebe. Schick die Kutsche zum Ritter. So reicht eine einzige Fahrt für alle eigenen Betriebe an dieser Ecke.",
        listOf(
            Strategieschritt(R.drawable.katalog_kutsche, "Eine gemeinsame Ecke wählen",
                "Nach der Entdeckung von Eisen kannst du im Rohstoffstandard am Marktplatz oder Steg über „+“ einen Ritter aufstellen. Er kostet 2 Nahrung, 1 Wolle und 1 Eisen. Im Beispiel steht er an der gemeinsamen Ecke von Förster und Ackerbau."),
            Strategieschritt(R.drawable.katalog_ritter, "Den Ritter anschließen",
                "Wähle am Standort unter „Kutschen“ eine freie Kutsche und tippe auf den Ritter. Die angrenzenden Felder erhalten einen Ertragsring mit Faktor 1. Die Erträge gehen ins Lagernetz des Standorts."),
            Strategieschritt(R.drawable.katalog_grube, "Die Strecke verlängern",
                "Liegt die Grube weiter weg, wähle am angeschlossenen Ritter „Kutschen“ und schicke eine zweite Kutsche zur Grube oder zu einem weiteren Ritter. Jeder Abschnitt bindet eine Kutsche."),
        ),
        "Marschiert der Ritter oder wird er angegriffen, gehen sein Ring und alle davon abhängigen Fahrten verloren, selbst bei einem Sieg. Die Kutschen werden wieder frei.",
    ),
    WACHE(
        "Ritter und Verteidigung", "Gebäude mit Rittern schützen",
        "Wo schützt ein Ritter am meisten?",
        "Wähle eine Ecke, an der mehrere wichtige Gebäude zusammentreffen. Ein Ritter bewacht automatisch bis zu sechs eigene Feldgebäude, auch ohne Kutsche und außerhalb der Ertragsringe.",
        listOf(
            Strategieschritt(R.drawable.katalog_ritter, "Die Marschvorschau nutzen",
                "Vergleiche beim Bewegen verschiedene Ecken. „Am Ziel geschützt“ zählt die Gebäude an der Zielecke. Unter „Reich → Truppen“ kannst du ihre Namen nachlesen."),
            Strategieschritt(R.drawable.katalog_pyromane, "Die ganze Produktionskette sichern",
                "An der gemeinsamen Ecke schützt dieselbe Wache Lehmgrube und Ziegelwerk vor Brandstiftung. Das gilt auch, wenn der Pyromane von einer anderen Ecke aus angreift."),
            Strategieschritt(R.drawable.katalog_panzer, "Die letzte Wache stehen lassen",
                "Solange eine eigene Wache an einer der drei Feldecken steht, ist das Gebäude auch vor Eroberung und Zerstörung geschützt. Eine zweite Wache an einer anderen Ecke sichert besonders wertvolle Betriebe ab."),
        ),
        "Lass den Ritter an deiner wichtigsten Kutschenverbindung stehen. Halte für das Abfangen von Pyromanen möglichst einen zweiten Ritter bereit.",
    ),
    ABFANGEN(
        "Ritter und Verteidigung", "Pyromanen abfangen",
        "Kannst du den Brand verhindern, ohne Krieg zu beginnen?",
        "Tippe im eigenen Zug auf den fremden Pyromanen. Prüfe die Eskorte, den vorgeschlagenen Ritter und den Weg, bevor du den Zugriff bestätigst.",
        listOf(
            Strategieschritt(R.drawable.katalog_pyromane, "Ohne Eskorte · Abfangen",
                "Ein Ritter genügt. Mit „Abfangen“ entfernst du den Pyromanen auch im Frieden. Jede Kante kostet pro Ritter eine Nahrung. An derselben Ecke ist der Zugriff kostenlos. Pyromanen von Verbündeten kannst du nicht abfangen."),
            Strategieschritt(R.drawable.katalog_ritter, "Mit Ritterwache · Kriegsrisiko",
                "Auch Ritter von Schutzpartnern an derselben Ecke können den Pyromanen begleiten. Gegen einen Wachritter brauchst du zwei Ritter an einer Ecke. Mit „Krieg erklären und abfangen“ greifst du die Eskorte an und beginnst einen Krieg. Im laufenden Krieg genügt „Abfangen“."),
            Strategieschritt(R.drawable.katalog_panzer, "Mit Panzer · Gebäude bewachen",
                "Gegen eine Panzereskorte können Ritter den Pyromanen nicht abfangen. Stelle deine Ritter stattdessen an die bedrohten Betriebe. Eine Wache schützt schon, bevor der Pyromane Feuer legt."),
        ),
        "Ab dem Goldstandard kann ein Pyromane mehrere unbewachte Gebäude an derselben Ecke treffen. Sichere zuerst die Ecke, an der ein einziger Brand die meisten Betriebe treffen würde.",
    ),
    ANNEKTION(
        "Krieg und Eroberung", "Annektion",
        "Wie übernimmst du einen gegnerischen Bahnhof oder Hafen?",
        "Gewinne die Belagerung und baue anschließend den Bahnhof oder Hafen wieder auf. Erst mit dem Wiederaufbau gehört der Standort dir.",
        listOf(
            Strategieschritt(R.drawable.verwaltungsstandort_bahnhof, "Die Zufahrten sperren",
                "Besetze im Krieg mit Panzern direkt am Standort alle Gleise, die zu einem anderen Bahnhof führen. Gibt es keine solche Verbindung, genügt ein Panzer auf einer beliebigen angrenzenden Kante."),
            Strategieschritt(R.drawable.verwaltungsstandort_hafen, "Die Belagerung aufrechterhalten",
                "Nach ${EckGebaeudeTyp.BAHNHOF.belagerungsRunden} vollen Runden wird der Bahnhof oder Hafen zur neutralen Ruine. Bei einem Großbahnhof oder Großhafen dauert es ${EckGebaeudeTyp.GROSSBAHNHOF.belagerungsRunden} volle Runden. Jede Plünderung verlängert die Belagerung um eine Runde. Der Hauptbahnhof bleibt beim Gegner."),
            Strategieschritt(R.drawable.rohstoff_ziegel, "Den Standort wiederaufbauen",
                "Plane vor dem Sieg eine eigene Handelsroute zur Ruine ein. Ist der Weg frei, wähle „Reparieren“ für 3 Ziegel und 2 Kohle. Wer zuerst wiederaufbaut, übernimmt den Standort."),
        ),
        "Im Kapitelspiel kannst du ab dem Goldstandard im Krieg einen Panzer auf die unbewachte Standortecke ziehen und „Belagern“ wählen. Bei Erfolg übernimmst du den Bahnhof oder Hafen direkt, ohne Wiederaufbau.",
        Strategievergleich("Wer baut den Hafen nach deinem Sieg zuerst wieder auf?", listOf(
            "Niemand" to "Die Ruine ist neutral. Der Hafen gehört noch niemandem.",
            "Du" to "Der Hafen gehört jetzt dir. Die Annektion ist abgeschlossen.",
            "Der Gegner" to "Der bisherige Besitzer gewinnt den Hafen zurück, obwohl du die Belagerung gewonnen hast.",
            "Ein Dritter" to "Der Hafen gehört dem dritten Spieler. Auch wer am Krieg unbeteiligt war, darf die Ruine wiederaufbauen.",
        )),
    ),
    GENOZID(
        "Krieg und Eroberung", "Genozid",
        "Wann meldet das Spiel einen Genozid?",
        "Erobert dein Panzer im Krieg den letzten Standort eines Reichs ohne Hauptbahnhof, scheidet der Gegner aus. Du übernimmst auch seine übrigen Gebäude.",
        listOf(
            Strategieschritt(R.drawable.katalog_panzer, "Der letzte Standort",
                "Am Ende der Belagerung zählt jeder Standort. Schon ein weiterer Marktplatz oder Steg hält das Reich im Spiel. Ein Hauptbahnhof bleibt auch bei einer Niederlage im Besitz des Gegners."),
            Strategieschritt(R.drawable.katalog_marktplatz, "Die internationale Allianz",
                "Verdrängst du ein Reich, warnt dich die internationale Gemeinschaft. Die übrigen Bots verbünden sich sofort gegen dich. Menschliche Spieler wählen „Allianz beitreten“ oder „Ablehnen“."),
            Strategieschritt(R.drawable.verwaltungsstandort_hauptbahnhof, "Das Ende des Allianzkriegs",
                "Die Allianz hat keinen Anführer. Frieden und Austritt sind ausgeschlossen. Du musst jedes Mitglied einzeln besiegen. Ein Sieg am Hauptbahnhof eines Mitglieds beendet den Krieg nur für dieses Reich. Siegt die Allianz an deinem Hauptbahnhof, endet der Allianzkrieg für alle."),
        ),
        "Auch während der Belagerung kannst du deinen Hauptbahnhof einrichten. Wähle unter „Reich“ einen geeigneten Marktplatz und tippe vor Rundenende auf „Reichszentrale bestätigen“.",
        Strategievergleich("Dein Marktplatz wird belagert. Was besitzt du bei Rundenende?", listOf(
            "Nur den Markt" to "Mit dem Markt verlierst du deinen letzten Standort. Du scheidest aus und die übrigen Reiche können sich gegen den Angreifer verbünden.",
            "Markt und Steg" to "Du verlierst den Markt, behältst aber den Steg. Du bleibst in der Partie.",
            "Hauptbahnhof" to "Du hast den Markt rechtzeitig zum Hauptbahnhof umgebaut. Er bleibt in deinem Besitz und du spielst weiter.",
        )),
    ),
}
