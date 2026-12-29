package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.fachlogik.modell.*

/** Exportierte GLBs: X = Längsachse, Y = Höhe, Ursprung = Bodenmitte. */
enum class SpielbrettModellAsset(val datei: String, val breite: Float, val tiefe: Float, val hoehe: Float) {
    HAUPTBAHNHOF("hauptbahnhof.glb", 1.500000f, 1.235000f, 1.300000f),
    BAHNHOF("bahnhof.glb", 1.500000f, 1.235000f, 0.708000f),
    GROSSBAHNHOF("grossbahnhof.glb", 1.500000f, 1.235000f, 0.919000f),
    SPIEL_BAHNHOF("spiel_bahnhof.glb", 1.350000f, 0.799000f, 0.708000f),
    SPIEL_GROSSBAHNHOF("spiel_grossbahnhof.glb", 1.350000f, 0.799000f, 0.919000f),
    SPIEL_HAUPTBAHNHOF("spiel_hauptbahnhof.glb", 1.350000f, 0.770000f, 1.300000f),
    HALLE_01("halle_01.glb", 1.069343f, 1.010000f, 0.486000f),
    HALLE_03("halle_03.glb", 1.069343f, 1.171328f, 0.486000f),
    HALLE_05("halle_05.glb", 1.154114f, 1.171328f, 0.486000f),
    HALLE_07("halle_07.glb", 1.154114f, 1.171328f, 0.486000f),
    HALLE_09("halle_09.glb", 1.264000f, 1.010000f, 0.486000f),
    HALLE_11("halle_11.glb", 1.264000f, 1.171328f, 0.486000f),
    HALLE_13("halle_13.glb", 1.264000f, 1.171328f, 0.486000f),
    HALLE_15("halle_15.glb", 1.264000f, 1.171328f, 0.486000f),
    HALLE_21("halle_21.glb", 1.154114f, 1.332656f, 0.486000f),
    HALLE_23("halle_23.glb", 1.154114f, 1.332656f, 0.486000f),
    HALLE_27("halle_27.glb", 1.264000f, 1.332656f, 0.486000f),
    HALLE_31("halle_31.glb", 1.264000f, 1.332656f, 0.486000f),
    HALLE_63("halle_63.glb", 1.264000f, 1.332656f, 0.486000f),
    HALLE_KUPPEL("halle_kuppel.glb", 0.360000f, 0.414000f, 0.190000f),
    HALLE_UHRTURM("halle_uhrturm.glb", 0.299813f, 0.299813f, 0.422000f),
    SPEICHER_00("speicher_00.glb", 0.850437f, 0.982000f, 0.499000f),
    SPEICHER_01("speicher_01.glb", 0.921218f, 0.982000f, 0.499000f),
    SPEICHER_03("speicher_03.glb", 0.921218f, 1.029549f, 0.499000f),
    SPEICHER_05("speicher_05.glb", 0.932793f, 1.029549f, 0.499000f),
    SPEICHER_07("speicher_07.glb", 0.932793f, 1.029549f, 0.499000f),
    SPEICHER_09("speicher_09.glb", 0.992000f, 0.982000f, 0.499000f),
    SPEICHER_11("speicher_11.glb", 0.992000f, 1.029549f, 0.499000f),
    SPEICHER_13("speicher_13.glb", 0.992000f, 1.029549f, 0.499000f),
    SPEICHER_15("speicher_15.glb", 0.992000f, 1.029549f, 0.499000f),
    SPEICHER_21("speicher_21.glb", 0.932793f, 1.077097f, 0.499000f),
    SPEICHER_23("speicher_23.glb", 0.932793f, 1.077097f, 0.499000f),
    SPEICHER_27("speicher_27.glb", 0.992000f, 1.077097f, 0.499000f),
    SPEICHER_31("speicher_31.glb", 0.992000f, 1.077097f, 0.499000f),
    SPEICHER_63("speicher_63.glb", 0.992000f, 1.077097f, 0.499000f),
    HAFEN_STEG("hafen_steg.glb", 0.707000f, 0.262500f, 0.422000f),
    HAFEN_STEG_RECHTS("hafen_steg_rechts.glb", 0.707000f, 0.262500f, 0.422000f),
    HAFEN_KRANKAI("hafen_krankai.glb", 0.707000f, 0.450000f, 0.987358f),
    HAFEN_KRANKAI_RECHTS("hafen_krankai_rechts.glb", 0.707000f, 0.450000f, 0.987358f),
    HAFEN_FEUER("hafen_feuer.glb", 0.273904f, 0.288000f, 0.759000f),
    HAFEN("hafen.glb", 1.314500f, 1.230000f, 0.954813f),
    GROSSHAFEN("grosshafen.glb", 1.315704f, 1.230000f, 0.954813f),
    EISENBAHNLINIE("eisenbahnlinie.glb", 1.400000f, 0.420000f, 0.117500f),
    DIESELLOK("diesellok.glb", .504f, .18f, .21f),
    LASTKRAFTWAGEN("lastkraftwagen.glb", .367f, .164f, .173f),
    DAMPFLOK("dampflok.glb", .504f, .18f, .21f),
    KOHLEWAGEN("kohlewagen.glb", .384f, .167f, .148f),
    HOLZWAGEN("holzwagen.glb", .384f, .16f, .159f),
    GUETERWAGEN("gueterwagen.glb", .384f, .17f, .178f),
    FRACHTSCHIFF("frachtschiff.glb", 1.664000f, 0.576427f, 0.660000f),
    GESCHAEFTSBANK("geschaeftsbank.glb", 1.34f, 1.07f, 1.332f),
    GESCHAEFTSBANK_EINE_ANLEIHE("geschaeftsbank_eine_anleihe.glb", 1.34f, 1.07f, 1.332f),
    GESCHAEFTSBANK_ZWEI_ANLEIHEN("geschaeftsbank_zwei_anleihen.glb", 1.34f, 1.07f, 1.332f),
    GESCHAEFTSBANK_VIELE_ANLEIHEN("geschaeftsbank_viele_anleihen.glb", 1.34f, 1.07f, 1.332f),
    ZENTRALBANK("zentralbank.glb", 1.94f, 1.53f, 1.895f),
    VIEHHOF("viehhof.glb", 1.500000f, 0.920000f, 0.780000f),
    ANGLER("angler.glb", 1.440000f, 0.720000f, 0.780261f),
    METZGER("metzger.glb", 1.500000f, 0.750000f, 0.920000f),
    FELD("feld.glb", 1.240000f, 0.963000f, 0.789000f),
    WINDMUEHLE("windmuehle.glb", 1.226669f, 0.993015f, 1.599000f),
    BRAUEREI("brauerei.glb", 1.500000f, 0.750000f, 0.961000f),
    SYNTHETIK_KOHLEWERK("synthetik_kohlewerk.glb", 1.28f, .96f, .9875f),
    BAECKER("baecker.glb", 1.500000f, 0.750000f, 0.984000f),
    ZIEGELBRENNER("ziegelbrenner.glb", 1.195000f, 0.770000f, 1.050000f),
    LEHMINE("lehmine.glb", 1.561000f, 1.459000f, 1.556000f),
    SCHREINER("schreiner.glb", 1.500000f, 0.750000f, 0.814000f),
    FOERSTER("foerster.glb", 1.500000f, 0.750000f, 0.787800f),
    BOHRINSEL("bohrinsel.glb", 1.230000f, 0.940000f, 1.463000f),
    BOHRTURM("bohrturm.glb", 1.150000f, 0.850000f, 1.390000f),
    RAFFINERIE("raffinerie.glb", 1.300000f, 0.920000f, 1.464000f),
    SYNTHETIK_RAFFINERIE("synthetik_raffinerie.glb", 1.300000f, 0.920000f, 1.291000f),
    KOHLEMINE("kohlemine.glb", 1.561000f, 1.459000f, 1.556000f),
    STAHLFABRIK("stahlfabrik.glb", 1.322000f, 0.956000f, 1.319500f),
    EISENMINE("eisenmine.glb", 1.561000f, 1.459000f, 1.556000f),
    LAGER("lager.glb", 1.360000f, 1.020000f, 0.857500f),
    PANZER("panzer.glb", 1.185000f, 0.670000f, 0.565000f),
    KRIEGSSCHIFF("kriegsschiff.glb", 1.664000f, 0.576427f, 0.760000f),
    ABBAUEINHEIT("abbaueinheit.glb", 0.905000f, 0.500000f, 0.722868f),
    MARKIERUNG("markierung.glb", 0.720000f, 0.720000f, 0.690000f),
    TEICH("teich.glb", 1.740000f, 1.506884f, 0.091000f),
    GELAENDE_EBENE("gelaende_ebene.glb", 1.290000f, 1.489564f, 0.080000f),
    GELAENDE_WALD("gelaende_wald.glb", 1.290000f, 1.489564f, 0.624000f),
    GELAENDE_GEBIRGE("gelaende_gebirge.glb", 1.290000f, 1.489564f, 0.580000f),
    GELAENDE_WUESTE("gelaende_wueste.glb", 1.290000f, 1.489564f, 0.240000f),
    GELAENDE_SUMPF("gelaende_sumpf.glb", 1.290000f, 1.489564f, 0.300000f),
    GELAENDE_EIS("gelaende_eis.glb", 1.290000f, 1.489564f, 0.350000f),
    GELAENDE_WASSER("gelaende_wasser.glb", 1.290000f, 1.489564f, 0.080000f),
    SPIEL_GELAENDE_EBENE("spiel_gelaende_ebene.glb", 1.290000f, 1.489564f, 0.080000f),
    SPIEL_GELAENDE_WALD("spiel_gelaende_wald.glb", 1.290000f, 1.489564f, 0.624000f),
    SPIEL_GELAENDE_GEBIRGE("spiel_gelaende_gebirge.glb", 1.290000f, 1.489564f, 0.580000f),
    SPIEL_GELAENDE_WUESTE("spiel_gelaende_wueste.glb", 1.290000f, 1.489564f, 0.240000f),
    SPIEL_GELAENDE_SUMPF("spiel_gelaende_sumpf.glb", 1.290000f, 1.489564f, 0.300000f),
    SPIEL_GELAENDE_EIS("spiel_gelaende_eis.glb", 1.290000f, 1.489564f, 0.350000f),
    VORKOMMEN_WASSEROEL("vorkommen_wasseroel.glb", 0.418465f, 0.440000f, 0.290000f),
    VORKOMMEN_ROHOEL("vorkommen_rohoel.glb", 0.680000f, 0.680000f, 0.230000f),
    VORKOMMEN_EISENERZ("vorkommen_eisenerz.glb", 0.765000f, 0.670000f, 0.420000f),
    VORKOMMEN_KOHLE("vorkommen_kohle.glb", 0.707984f, 0.641402f, 0.320000f),
    VORKOMMEN_LEHM("vorkommen_lehm.glb", 0.756480f, 0.768150f, 0.230000f),
    ROHSTOFF_NAHRUNG("rohstoff_nahrung.glb", 1.01f, 1.01f, 0.50f),
    ROHSTOFF_FLEISCH("rohstoff_fleisch.glb", 0.896526f, 0.792111f, 0.367f),
    ROHSTOFF_WOLLE("rohstoff_wolle.glb", 1.053370f, 0.943179f, 0.946f),
    ROHSTOFF_FISCH("rohstoff_fisch.glb", 1.262862f, 0.350026f, 0.638571f),
    ROHSTOFF_WEIZEN("rohstoff_weizen.glb", 0.832513f, 0.240000f, 0.994726f),
    ROHSTOFF_MEHL("rohstoff_mehl.glb", 0.915718f, 0.803145f, 0.821000f),
    ROHSTOFF_LEHM("rohstoff_lehm.glb", 0.80f, 0.80f, 0.774f),
    ROHSTOFF_ZIEGEL("rohstoff_ziegel.glb", 0.94f, 0.78f, 0.609f),
    ROHSTOFF_BRETTER("rohstoff_bretter.glb", 1.202f, 0.65f, 0.5345f),
    ROHSTOFF_STAMM("rohstoff_stamm.glb", 0.90f, 0.604f, 0.575f),
    ROHSTOFF_ROHOEL("rohstoff_rohoel.glb", 0.904f, 0.774515f, 0.859f),
    ROHSTOFF_SCHWEROEL("rohstoff_schweroel.glb", 0.904f, 0.774515f, 0.859f),
    ROHSTOFF_DIESEL("rohstoff_diesel.glb", 0.904f, 0.774515f, 0.859f),
    ROHSTOFF_KOHLE("rohstoff_kohle.glb", 0.895f, 0.785f, 0.70f),
    ROHSTOFF_STAHL("rohstoff_stahl.glb", 0.94f, 0.78f, 0.609f),
    ROHSTOFF_EISEN("rohstoff_eisen.glb", 0.895f, 0.785f, 0.70f),
    MARKTPLATZ("marktplatz.glb", 1.600000f, 1.385641f, 0.820355f),
    GROSSMARKTPLATZ("grossmarktplatz.glb", 1.600000f, 1.385641f, 0.920000f),
    MARKTPLATZ_UNVERSORGT("marktplatz_unversorgt.glb", 1.600000f, 1.385641f, 0.820355f),
    GROSSMARKTPLATZ_UNVERSORGT("grossmarktplatz_unversorgt.glb", 1.600000f, 1.385641f, 0.920000f),
    MUENZPRAEGER("muenzpraeger.glb", 1.24f, 0.90f, 1.223f),
    BANK("bank.glb", 1.093000f, 0.700000f, 0.763000f),
    LAGERHUETTE("lagerhuette.glb", 1.093000f, 0.700000f, 0.763000f),
    HUETTEN_2("huetten_2.glb", 1.105570f, 0.343000f, 0.373870f),
    HUETTEN_3("huetten_3.glb", 1.105570f, 0.773000f, 0.373870f),
    LAGER_2("lager_2.glb", 1.360000f, 1.020000f, 1.162500f),
    LAGER_3("lager_3.glb", 1.360000f, 1.020000f, 1.467500f),
    LASTKUTSCHE("lastkutsche.glb", 1.61f, .526f, .805f),
    FLACHWAGEN("flachwagen.glb", .384f, .16f, .159f),
    GRUBE("grube.glb", 1.118304f, 0.927453f, 1.137000f),
    GOLDMINE("goldmine.glb", 1.561000f, 1.459000f, 1.556000f),
    VORKOMMEN_GOLD("vorkommen_gold.glb", 1.118304f, 0.927453f, 0.610000f),
    ROHSTOFF_GOLD("rohstoff_gold.glb", 0.970000f, 0.670000f, 0.460000f),
    STEG("steg.glb", 1.203000f, 0.540500f, 0.417000f),
    SEGELBOOT("segelboot.glb", 1.162752f, 0.442333f, 1.145000f),
    KUTSCHE("kutsche.glb", 1.610000f, 0.526000f, 0.805000f),
    RITTER("ritter.glb", 0.724911f, 0.307000f, 1.330000f),
    PYROMANE("pyromane.glb", 0.844367f, 0.636912f, 1.452888f),
    BRANDRUINE("brandruine.glb", 1.5f, 1f, .8305f),
    METEORITENKRATER("meteoritenkrater.glb", 2.228570f, 2.216844f, .648974f),
    KATALOG_MARK("katalog_mark.glb", 0.21f, 0.142f, 0.217f),
    KATALOG_ANLEIHE("katalog_anleihe.glb", 0.82f, 1.1f, 0.0835f);

    val assetPfad: String get() = "spielbrett/$datei"
    val istVorkommen: Boolean get() = name.startsWith("VORKOMMEN_")
    val istOelvorkommen: Boolean get() = this == VORKOMMEN_ROHOEL || this == VORKOMMEN_WASSEROEL

    internal fun fuerDarstellung(spielDarstellung: Boolean): SpielbrettModellAsset =
        if (spielDarstellung && name.startsWith("GELAENDE_") && this != GELAENDE_WASSER) {
            valueOf("SPIEL_$name")
        } else this

    /** Nur auf dem Brett übernimmt das Gleisnetz die Zufahrten der Katalogmodelle. */
    internal fun ohneFestesGleis(): SpielbrettModellAsset = when (this) {
        BAHNHOF -> SPIEL_BAHNHOF
        GROSSBAHNHOF -> SPIEL_GROSSBAHNHOF
        HAUPTBAHNHOF -> SPIEL_HAUPTBAHNHOF
        else -> this
    }

    companion object {
        // Die vorhandenen Modelle behalten die Kennungen aus der Blender-Sammlung.
        fun fuerBauteil(typ: BauteilTyp): SpielbrettModellAsset =
            if (typ == BauteilTyp.ACKERBAU) FELD else valueOf(typ.name)
        fun fuerRohstoff(rohstoff: Rohstoff): SpielbrettModellAsset =
            if (rohstoff == Rohstoff.GETREIDE) ROHSTOFF_WEIZEN else valueOf("ROHSTOFF_${rohstoff.name}")
        fun fuerGelaende(typ: GelaendeTyp): SpielbrettModellAsset = valueOf("GELAENDE_${typ.name}")
        fun fuerVorkommen(typ: VorkommensArt): SpielbrettModellAsset = valueOf("VORKOMMEN_${typ.name}")
        fun fuerForm(form: SpielObjektForm): SpielbrettModellAsset = when (form) {
            SpielObjektForm.SCHIENE -> EISENBAHNLINIE
            else -> valueOf(form.name)
        }
    }
}

/** Auch auf kleinen 3D-Karten entstehen Wald und Gebirge aus ihren Nachbarfeldern. */
internal fun DreieckTyp.landmodell(abgeschraegt: Boolean): SpielbrettModellAsset? =
    if (relief == DreieckRelief.GEBIRGE || modellAsset == SpielbrettModellAsset.GELAENDE_WALD) null
    else modellAsset?.fuerDarstellung(abgeschraegt)

/** GLB-Gelände zeigt mit der Spitze nach +X; die Karte verwendet +/-Z. */
internal fun gelaendeModellDrehung(ausrichtung: DreieckAusrichtung): Float =
    if (ausrichtung == DreieckAusrichtung.OBEN) 90f else -90f

internal val gelaendeModellSkalierung: Float get() = GRUNDDREIECK_HOEHE / 1.29f
internal const val MODELL_BODEN_DICKE = 0.08f
