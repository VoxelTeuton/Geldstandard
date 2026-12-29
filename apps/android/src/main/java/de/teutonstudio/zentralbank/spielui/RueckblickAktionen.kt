package de.teutonstudio.zentralbank.spielui

import de.teutonstudio.zentralbank.R
import de.teutonstudio.zentralbank.fachlogik.ablauf.Rundenaktion
import de.teutonstudio.zentralbank.fachlogik.kapitel.*
import de.teutonstudio.zentralbank.fachlogik.kapitel.Vorgang.*
import de.teutonstudio.zentralbank.fachlogik.modell.*
import de.teutonstudio.zentralbank.schnittstelle.theme.Zeichen

internal enum class RueckblickFilter(val titel: String, val symbol: Zeichen, val breite: Float) {
    ALLE("Alle",Zeichen.Menue,1f),
    BAUTEN("Bau",Zeichen.Hammer,1f),
    HANDEL("Handel",Zeichen.Wechsel,1.35f),
    TRANSPORT("Transport",Zeichen.Transport,1.45f),
    MILITAER("Marsch",Zeichen.Schild,1.15f)
}

internal val Rundenaktion.filter get() = when (art) {
    BAU,AUSBAU,UMZUG,RENOVIEREN,ABRISS,SCHIENEN,REPARIEREN,BESTAETIGEN,PAUSE,
    VERARBEITEN,LAUF_ZURUECK,AUTO_AN,AUTO_AUS -> RueckblickFilter.BAUTEN
    VERBINDEN,ANSCHLUSS,FUHRPARK,FREIGEBEN,UMLAGERN,SEGELFAHRT_BEENDEN,
    KUTSCHENFAHRT_BEENDEN -> RueckblickFilter.TRANSPORT
    KRIEG,FRIEDEN,EINHEIT,MARSCH,EROBERN,PLUENDERN,BELAGERN,AUFGEBEN,ALLIANZANTWORT,
    SCHUTZBUENDNIS,BUENDNIS_ENDE,FRIEDENSANGEBOT,KRIEGSBEITRITT,VERTRAGSANTWORT,
    ZERSTOEREN,BRAND_LEGEN -> RueckblickFilter.MILITAER
    else -> RueckblickFilter.HANDEL
}

internal val Fahrzeug.rueckblickBild get() = when(this) {
    Fahrzeug.RITTER -> R.drawable.katalog_ritter
    Fahrzeug.PANZER -> R.drawable.katalog_panzer
    Fahrzeug.KRIEGSSCHIFF -> R.drawable.katalog_kriegsschiff
    Fahrzeug.PYROMANE -> R.drawable.katalog_pyromane
    Fahrzeug.KUTSCHE -> R.drawable.katalog_kutsche
    Fahrzeug.LKW -> R.drawable.katalog_lastkraftwagen
    Fahrzeug.FRACHTER -> R.drawable.handelslinie_frachtschiff
    Fahrzeug.SEGELBOOT -> R.drawable.katalog_segelboot
    Fahrzeug.BAHN -> R.drawable.handelslinie_eisenbahnlinie
}

private fun KartenEcke.punkt() = "($x, $y)"
private fun KartenOrt.position() = when (this) {
    is KartenOrt.Ecke -> "Ecke "+position.punkt()
    is KartenOrt.Feld -> "Feld (${position.zeile}, ${position.spalte})"
    is KartenOrt.Kante -> "Kante "+position.anfang.punkt()+" – "+position.ende.punkt()
}

internal fun Rundenaktion.beschreibung(): String {
    val gebaeude=if (bohrinsel) "Bohrinsel" else bau?.standortname(modern)?.let { it+(nummer?.let { n -> " № $n" } ?: "") }
    val titel=when (art) {
        BAU -> "gebaut"
        AUSBAU -> "ausgebaut"
        UMZUG -> "versetzt"
        RENOVIEREN,BESTAETIGEN -> "modernisiert"
        ABRISS -> "abgerissen"
        SCHIENEN -> "Gleis gebaut"
        REPARIEREN -> "repariert"
        VERBINDEN,ANSCHLUSS -> "Verbindung eingerichtet"
        FUHRPARK -> "Fuhrpark erweitert"
        UMLAGERN -> "Umlagerung"
        FREIGEBEN -> "Lagerplatz freigegeben"
        KUTSCHENFAHRT_BEENDEN -> "Kutschenfahrt beendet"
        SEGELFAHRT_BEENDEN -> "Schiffsverbindung beendet"
        ANGEBOT -> "Angebot erstellt"
        DIREKTTAUSCH -> "Direkthandel"
        ANNEHMEN -> "Angebot angenommen"
        HANDEL_ABLEHNEN -> "Angebot abgelehnt"
        STORNO -> "Angebot zurückgezogen"
        STEGTAUSCH -> "Stegtausch"
        IMPORT -> "Import"
        EXPORT -> "Export"
        EINLAGERN -> "Einzahlung"
        AUSLAGERN -> "Auszahlung"
        VERKAUFEN -> "Goldverkauf"
        EINLOESEN -> "Gold eingelöst"
        PRAEGEN -> "Münzen geprägt"
        SCHMELZEN -> "Münzen eingeschmolzen"
        SCHENKEN -> "Schenkung"
        TILGEN -> "Tilgung"
        KREDIT -> "Kredit"
        ANLEIHE -> "Anleihe"
        KRIEG -> "Krieg erklärt"
        FRIEDEN -> "Frieden geschlossen"
        SCHUTZBUENDNIS -> "Schutzbündnis angeboten"
        BUENDNIS_ENDE -> "Schutzbündnis beendet"
        HANDELSBUENDNIS -> "Handelsbündnis angeboten"
        HANDELSBUENDNIS_ENDE -> "Handelsbündnis beendet"
        FRIEDENSANGEBOT -> "Frieden angeboten"
        KRIEGSBEITRITT -> "Kriegsbeitritt"
        VERTRAGSANTWORT,ALLIANZANTWORT -> if (bestaetigt) "Zugestimmt" else "Abgelehnt"
        EINHEIT -> "Einheit aufgestellt"
        MARSCH -> "$menge ${fahrzeug?.verkehrsname ?: if (menge==1) "Einheit" else "Einheiten"} bewegt"
        BELAGERN -> "belagert"
        EROBERN -> "erobert"
        PLUENDERN -> "geplündert"
        ZERSTOEREN -> "zerstört"
        BRAND_LEGEN -> "Brand gelegt"
        AUFGEBEN -> "Aufgegeben"
        VERARBEITEN -> "Verarbeitung"
        LAUF_ZURUECK -> "Lauf zurückgenommen"
        AUTO_AN -> "Automatik ein"
        AUTO_AUS -> "Automatik aus"
        PAUSE -> "Betrieb umgestellt"
        else -> art.name.lowercase().replace('_',' ').replaceFirstChar(Char::uppercase)
    }
    val waren=listOfNotNull(geben?.liefermenge(menge),nehmen?.liefermenge(gegenmenge)).joinToString(" ⇄ ").ifEmpty { null }
    val weg=listOfNotNull(von?.position(),ort?.position()).joinToString(" → ").ifEmpty { null }
    return listOfNotNull(listOfNotNull(gebaeude,titel).joinToString(" ").replaceFirstChar(Char::uppercase),
        fahrzeug?.takeUnless { art==MARSCH }?.verkehrsname,partner,waren,betrag?.zuMarkString(),weg).joinToString(" · ")
}
