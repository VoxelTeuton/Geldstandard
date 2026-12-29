package de.teutonstudio.zentralbank.datenbank

operator fun Map<JuristischePerson, Zahlungsmittel>.plus(
    other: Map<JuristischePerson, Zahlungsmittel>,
): Map<JuristischePerson, Zahlungsmittel> = (keys + other.keys).associateWith {
    getOrDefault(it, Zahlungsmittel()) + other.getOrDefault(it, Zahlungsmittel())
}

operator fun Map<JuristischePerson, Zahlungsmittel>.minus(
    other: Map<JuristischePerson, Zahlungsmittel>,
): Map<JuristischePerson, Zahlungsmittel> = (keys + other.keys).associateWith {
    getOrDefault(it, Zahlungsmittel()) - other.getOrDefault(it, Zahlungsmittel())
}

fun Map<JuristischePerson, Zahlungsmittel>.handelt(handel: Handel): Map<JuristischePerson, Zahlungsmittel> =
    this + mapOf(handel.besitzer to handel.erhalteBetrag()) - mapOf(handel.erwerber to handel.erhalteBetrag())

fun Map<JuristischePerson, Zahlungsmittel>.emittiert(anleihe: Anleihe, an: JuristischePerson): Map<JuristischePerson, Zahlungsmittel> =
    this + (anleihe.schuldiger to anleihe.sondervermögen).toMap() - mapOf(an to anleihe.sondervermögen)

fun Map<JuristischePerson, Zahlungsmittel>.tilgt(anleihe: Anleihe, an: JuristischePerson): Map<JuristischePerson, Zahlungsmittel> =
    this - mapOf(anleihe.schuldiger to anleihe.sondervermögen) + mapOf(an to anleihe.sondervermögen)

fun Map<JuristischePerson, Zahlungsmittel>.zins(anleihe: Anleihe, an: JuristischePerson): Map<JuristischePerson, Zahlungsmittel> =
    this + mapOf(an to anleihe.unvermögen) - mapOf(anleihe.schuldiger to anleihe.unvermögen)

fun Map<JuristischePerson, Zahlungsmittel>.zinsVerbindlichkeit(anleihe: Anleihe, an: JuristischePerson): Map<JuristischePerson, Zahlungsmittel> =
    this - mapOf(an to anleihe.unvermögen) + mapOf(anleihe.schuldiger to anleihe.unvermögen)

private fun <K, V> MutableMap<K, V>.ersetzeDurch(neu: Map<K, V>) {
    clear()
    putAll(neu)
}

fun MutableMap<JuristischePerson, Zahlungsmittel>.handelt(handel: Handel) =
    ersetzeDurch(toMap().handelt(handel))

fun MutableMap<JuristischePerson, Zahlungsmittel>.emittiert(anleihe: Anleihe, an: JuristischePerson) =
    ersetzeDurch(toMap().emittiert(anleihe, an))

fun MutableMap<JuristischePerson, Zahlungsmittel>.tilgt(anleihe: Anleihe, an: JuristischePerson) =
    ersetzeDurch(toMap().tilgt(anleihe, an))

fun MutableMap<JuristischePerson, Zahlungsmittel>.zins(anleihe: Anleihe, an: JuristischePerson) =
    ersetzeDurch(toMap().zins(anleihe, an))
