package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.fachlogik.modell.BauteilTyp.*
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff.*
import de.teutonstudio.zentralbank.spielbrett.SpielbrettModellAsset as Modell

/** Die Artikel ergänzen die industriellen Einträge, ohne die Knoten des Wirtschaftsgraphs zu verdoppeln. */
internal fun KatalogEintrag.vorgaenger(): KatalogEintrag? {
    val marktBetreuung = " Im Rohstoffstandard kostet die Betreuung ab 10 Gebäuden zusätzlich 1 Brett je Zug. Ab 14 kommt 1 Ziegel hinzu. Danach wechseln sich Brett und Ziegel alle vier Gebäude ab."
    fun alt(id: String, name: String, modell: Modell, bild: Int, text: String,
            kosten: Map<Rohstoff,Int>, bedarf: Map<Rohstoff,Int> = emptyMap()) =
        KatalogEintrag(id,name,text,historisch=true,symbol=bild,modell=modell,suchbegriffe="Rohstoffstandard $titel",
            rohstoffe=buildList {
                add(KatalogRohstoffe(KatalogRohstoffArt.BAU,"Baukosten",kosten))
                if (bedarf.isNotEmpty()) add(KatalogRohstoffe(KatalogRohstoffArt.FIX,"Versorgung je Zug",bedarf))
            })
    when (id) {
        "BAHNHOF" -> return alt("MARKTPLATZ","Marktplatz",Modell.MARKTPLATZ,R.drawable.katalog_marktplatz,
            "In Runde 0 setzt du den ersten Marktplatz kostenlos. Er lagert 20 Einheiten. Der innere Ring bringt den doppelten Ertrag, der äußere den einfachen. Teilen sich zwei fremde Marktplätze ein Landfeld in ihren Ringen, entsteht ein Grenzkonflikt. Mit „Zum Großmarktplatz“ baust du ihn im Standortring aus. Bis zum Schienenanschluss kannst du ihn im Frieden einmal pro Runde um eine Kante versetzen. Der Umzug kostet zusätzlich 1 Nahrung.$marktBetreuung",
            holzbau,marktplatzbedarf)
        "GROSSBAHNHOF" -> return alt("GROSSMARKTPLATZ","Großmarktplatz",Modell.GROSSMARKTPLATZ,R.drawable.katalog_grossmarktplatz,
            "Der Ausbau erhöht die Lagerkapazität auf 40. Die beiden inneren Ringe bringen doppelten Ertrag, der dritte einfachen. Ein Umzug kostet 2 Nahrung. Wähle im Goldstandard einen Großmarktplatz als Reichszentrale.$marktBetreuung",
            holzbau,grossmarktplatzbedarf)
        "HAFEN" -> return alt("STEG","Steg",Modell.STEG,R.drawable.katalog_steg,
            "Am Steg lagerst du 20 Einheiten. Über „Umziehen“ versetzt du ihn im Frieden einmal pro Runde für 1 Nahrung an eine benachbarte Küstenecke. Alle Segelbootfahrten müssen weiterhin möglich sein. Jeder nutzbare Steg liefert zwei Handelsplätze pro Zug. Der Inlandshandel legt den ersten Kurs fest. Am Steg zahlst du 1 Einheit der abgegebenen Ware als Aufschlag. Gold kannst du nur mit anderen Spielern handeln. Der Abschluss mit Aufschlag verteuert die eingeführte Ware beim Zugwechsel. Ab 4 betreuten Gebäuden braucht der Steg in diesem Kapitel zusätzlich 1 Brett, ab 8 auch 1 Ziegel. Danach wechseln sich Brett und Ziegel alle vier Gebäude ab.",
            mapOf(BRETTER to 2),stegbedarf)
        "LAGER" -> return alt("LAGERHUETTE","Lagerhütte",Modell.LAGERHUETTE,R.drawable.katalog_lagerhuette,
            "Baue bis zu drei Hütten auf einem Dreieck für 20, 40 oder 60 Einheiten. Bei der Renovierung entsteht immer eine Lagerhalle mit 80 Plätzen. Die Waren bleiben erhalten. Ziehe im Krieg an eine Ecke des unverteidigten Feldes und tippe auf die Hütte. Unter „Plündern“ wählst du Ware und Menge. Jeder Ritter oder Panzer kann einmal pro Runde plündern.",holzbau)
        "GESCHAEFTSBANK" -> return alt("KIPPER_WIGGER","Kipper & Wigger",Modell.BANK,R.drawable.katalog_bank,
            "Erst ab dem Goldstandard kannst du Kipper & Wigger bauen. Schließe ihn an einen versorgten Standort an. Unter Finanzen wählst du im Geldbeutel eine Prägung und schmilzt die Münzen ein. Das Gold kannst du beim Münzpräger neu prägen lassen. Mit dem Fiatstandard wird das Gebäude automatisch zur Geschäftsbank.",holzbau)
            .copy(suchbegriffe="Goldstandard Kipper&Wigger Geschäftsbank Münzen einschmelzen")
        "FRACHTSCHIFF" -> return alt("SEGELBOOT","Segelboot",Modell.SEGELBOOT,R.drawable.katalog_segelboot,
            "Segelboote verbinden zwei eigene Stege über beliebige Entfernungen. Zwischen den Stegen muss ein durchgehender Seeweg bestehen. Tippe am Steg auf „+“ und dann auf „Segelboot bauen“. Gehe über den mittleren Pfeil zurück und wähle unter „Segelboote“ das freie Boot. Tippe dann auf den Zielsteg. Die Linie auf dem Wasser zeigt die Route. Die Fahrt verbraucht keine Rohstoffe. Fährt zwischen denselben Stegen auch eine Kutsche, warnt der Zugplan vor der Doppelverbindung. Über den Eintrag mit dem Ziel kannst du die Fahrt an beiden Stegen beenden. Nach dem Kapitelwechsel kostet ein neues Frachtschiff 2 Stahl.",mapOf(BRETTER to 1,WOLLE to 1))
        "LASTKRAFTWAGEN" -> return alt("WARENKUTSCHE","Warenkutsche",Modell.KUTSCHE,R.drawable.katalog_kutsche,
            "Nach der Aufstellung stehen drei Kutschen bereit. Über „+“ und „Kutsche bauen“ im Ring eines Marktplatzes oder Stegs erweiterst du den gemeinsamen Fuhrpark. Unter „Kutschen“ siehst du die freien Kutschen und die Fahrten an diesem Standort. Tippe auf die Kutsche mit dem gewünschten Ziel und dann auf „Fahrt beenden“, um sie sofort neu einzusetzen. Kutschen verbinden Marktplätze oder einzelne Betriebe bis fünf Kanten über den Ertragsring hinaus. Ein eigener Ritter kann die Strecke verlängern. Von ihm fährt eine weitere Kutsche zur Goldgrube, zum nächsten Ritter oder zu einem zweiten eigenen Marktplatz. So verbindest du auch die Lager beider Märkte. Im Goldstandard ersetzt du die Kutschen zu Außenbetrieben durch Lkw.",mapOf(BRETTER to 1))
        "PANZER" -> return alt("RITTER","Berittener Ritter",Modell.RITTER,R.drawable.katalog_ritter,
            "Tippe auf einen Ritter und wähle im Truppenring „Bewegen“ oder „Kutschen“. Ein Ritter schützt bis zu sechs eigene Gebäude an seiner Ecke, auch außerhalb der Ringe. Gegner müssen zuerst die Wache besiegen. Ritter derselben Ecke können gemeinsam marschieren. Jede Kante kostet pro Ritter 1 Nahrung. Zwischen zwei Wasserfeldern brauchen Ritter eine gebaute Schienenbrücke oder einen aktiven Segelbootpfad. Pyromanen ohne Eskorte kannst du auch im Frieden abfangen. Im Krieg kannst du unbewachte Außenbetriebe mit Kutsche erobern, Lagerhütten plündern oder Feldgebäude zerstören. Für eine Belagerung brauchst du einen Panzer.",
            Fahrzeug.RITTER.truppenkosten).let { ritter ->
                ritter.copy(suchbegriffe="Rohstoffstandard Sieg und Verluste Truppengröße Übermacht Handelsbrücke Kutsche Goldgrube",
                    rohstoffe=ritter.rohstoffe + KatalogRohstoffe(KatalogRohstoffArt.VARIABEL,
                        "Marsch je Kante",mapOf(NAHRUNG to 1)),
                    angaben=listOf(KatalogAngabe("Ritter gegen Ritter",
                        "Bei Gleichstand fallen beide Gruppen. Bei einem Ritter Vorsprung bleibt einer übrig, bei zwei bleiben bis zu drei. Ab drei Rittern Vorsprung überlebt die ganze Gruppe. Gegen Panzer verlieren Ritter."),
                        pyromanenAbfangen,
                        pyromanenEskorte,
                        KatalogAngabe("Handelsbrücke",
                        "Wähle am Marktplatz eine freie Kutsche und tippe auf den Ritter. Sein Ring versorgt die angrenzenden Felder mit Faktor 1. Tippe auf den Ritter und wähle unter „Kutschen“ eine weitere Kutsche für eine Goldgrube, den nächsten Ritter oder einen zweiten eigenen Marktplatz. Marschiert der Ritter oder wird er angegriffen, verliert er den Ring. Die betroffenen Kutschen werden sofort frei.")))
            }
    }
    val typ = BauteilTyp.entries.firstOrNull { it.name==id } ?: return null
    if (typ.art!=BauteilArt.WIRTSCHAFTSREGION || typ in spaeteBetriebe) return null
    val altName = typ.vorgaengerName ?: return null
    val grube = typ.benoetigtesVorkommen != null
    val text = when (typ) {
        VIEHHOF -> "Der Viehhof liefert Fleisch für die Metzgerei und Wolle für die Netze des Fischers."
        ANGLER -> "Der Fischer verbraucht Wolle für seine Netze und liefert Fisch an die Metzgerei."
        GOLDMINE -> "Die Goldgrube fördert ganze Goldkilo. Ohne Anschluss bleibt das Gold an der Grube. In der Runde nach dem Bau erfahren alle Reiche, wie viele Förderrunden bleiben. Der Vorrat sinkt mit jedem geförderten Kilo. Seltene unerschöpfliche Quellen liefern immer höchstens 1 kg je Runde. Im Gebäudering und beim Zeigen auf die Grube siehst du die verbleibende Dauer. Nach dem letzten Kilo erhalten alle Reiche eine eigene Meldung. Das Goldsymbol verschwindet, gelagertes Gold bleibt abholbar. Auch Eroberungen und die erste Lieferung werden gemeldet. Gold dient als Tauschware. Die Förderung im Verhältnis zum gesamten Goldbestand bestimmt die Goldinflation."
        EISENMINE -> "Nach der Entdeckung liefert die Eisengrube Eisen für Ritter. Stahl kannst du erst im Goldstandard herstellen."
        KOHLEMINE -> "Nach der Entdeckung liefert die Kohlegrube Kohle. Lege Vorräte für den ersten Hauptbahnhof zurück."
        else -> beschreibung
    }
    return copy(id=if (grube) altName.uppercase() else "ALT_$id", titel=altName, kurzTitel=altName,
        beschreibung=text, historisch=true, suchbegriffe="Rohstoffstandard $titel",
        symbol=if (grube) R.drawable.katalog_grube else symbol,
        modell=if (grube) Modell.GRUBE else modell,
        rohstoffe=rohstoffe.map { if(it.art==KatalogRohstoffArt.BAU) it.copy(mengen=holzbau) else it },
        angaben=angaben.filter { it.titel=="Bauplatz" } + hinweiseZumRohstoffstandard(typ))
}

private val BauteilTyp.vorgaengerName: String?
    get() = when (this) {
        VIEHHOF -> "Viehhof"
        ANGLER -> "Fischer"
        LEHMINE -> "Lehmgrube"
        KOHLEMINE -> "Kohlegrube"
        EISENMINE -> "Eisengrube"
        GOLDMINE -> "Goldgrube"
        else -> null
    }

private fun hinweiseZumRohstoffstandard(typ: BauteilTyp) = buildList {
    if (typ in gruendung) {
        add(KatalogAngabe("Runde 0", "Ein Betrieb steht bei der Aufstellung kostenlos zur Verfügung."))
    }
    add(KatalogAngabe("Erster Ertrag", if (typ == ANGLER || typ.produktionsArt == ProduktionsArt.ABBAU)
        "Ab der Runde nach dem Bau." else "Bei ausreichenden Zutaten schon im Bauzug."))
    add(KatalogAngabe("Renovierung", "Nach dem Umbau von Standort und Anschluss kosten die Arbeiten 1 Brett und 1 Ziegel. Der Betrieb schafft danach doppelt so viele Produktionsläufe."))
}

/** Gleichnamige Betriebe haben in beiden Graphen denselben Artikel und dasselbe Rezept. */
internal fun KatalogEintrag.mitKapitelkosten(typ: BauteilTyp): KatalogEintrag {
    if (typ in spaeteBetriebe || typ == GESCHAEFTSBANK || typ == LAGER || typ.vorgaengerName != null) return this
    return copy(
        baukostenRohstoffstandard = holzbau,
        suchbegriffe = "Rohstoffstandard Goldstandard Fiatstandard Währungsstandard",
        angaben = angaben + hinweiseZumRohstoffstandard(typ),
    )
}

internal enum class KatalogZeilenart { DURCHGEHEND, RECHTS, PAAR }

private val nurIndustrielleEinzelartikel = setOf(
    SYNTHETIK_KOHLEWERK.name, STAHLFABRIK.name,
    HAUPTBAHNHOF.name, GROSSHAFEN.name, EISENBAHNLINIE.name,
    KriegsEinheitTyp.KRIEGSSCHIFF.name,
)

internal fun List<KatalogZiel>.zeilenart(): KatalogZeilenart = when {
    singleOrNull()?.eintrag?.id in nurIndustrielleEinzelartikel -> KatalogZeilenart.RECHTS
    size == 1 -> KatalogZeilenart.DURCHGEHEND
    else -> KatalogZeilenart.PAAR
}

internal fun KatalogBereich.kapitelseiten(): List<KatalogSeite> {
    val artikel = when (this) {
        KatalogBereich.WIRTSCHAFT -> listOf(wirtschaftsuebersicht) + eintraege()
        KatalogBereich.INFRASTRUKTUR -> listOf(instandhaltung) + eintraege()
        else -> eintraege()
    }
    val industriepaare = mapOf("BOHRTURM" to "BOHRINSEL", "RAFFINERIE" to "SYNTHETIK_RAFFINERIE")
    fun ziel(e: KatalogEintrag) = KatalogZiel(this,e)
    return artikel.filterNot { it.id in industriepaare.values }.map { eintrag ->
        val alt = eintrag.vorgaenger()
        val zweites = industriepaare[eintrag.id]
        when {
            alt!=null -> KatalogSeite(ziel(alt),ziel(eintrag))
            zweites!=null -> KatalogSeite(ziel(eintrag),ziel(artikel.single { it.id==zweites }))
            else -> KatalogSeite(ziel(eintrag))
        }
    }
}
