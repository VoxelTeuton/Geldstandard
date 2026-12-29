package de.teutonstudio.zentralbank.schnittstelle.ausgabe

import androidx.compose.ui.geometry.Offset
import de.teutonstudio.zentralbank.fachlogik.kapitel.grundwaren
import de.teutonstudio.zentralbank.fachlogik.modell.Rohstoff

/** Gleiche Koordinaten und Gesten wie im Industrieplan. Mengen kommen aus den verlinkten Artikeln. */
internal object PrimitiverWirtschaftsgraph {
    private val plaetze = buildMap {
        fun zeile(y: Float, vararg namen: String) {
            val x = listOf(106f,293f,464f,702f,889f,1060f,1360f)
            namen.forEachIndexed { i,id -> if (id.isNotEmpty()) put(id,Offset(x[i],y)) }
        }
        zeile(107f,"ACKERBAU","GETREIDE","WINDMUEHLE","MEHL","BAECKER","","GROSSMARKTPLATZ")
        zeile(193f,"","FLEISCH","","","BRAUEREI","NAHRUNG","MARKTPLATZ")
        put("ALT_VIEHHOF",Offset(106f,236f))
        zeile(279f,"","WOLLE","ALT_ANGLER","FISCH","METZGER","","STEG")
        zeile(412f,"FOERSTER","STAMM","SCHREINER","BRETTER")
        zeile(515f,"LEHMGRUBE","LEHM","ZIEGELBRENNER","ZIEGEL")
        zeile(648f,"GOLDGRUBE","GOLD","MUENZPRAEGER","KIPPER_WIGGER")
        zeile(751f,"EISENGRUBE","EISEN")
        zeile(854f,"KOHLEGRUBE","KOHLE")
        put("PYROMANE",Offset(1060f,335f))
        put("WARENKUTSCHE",Offset(1060f,460f))
        put("SEGELBOOT",Offset(1260f,460f))
        put("LAGERHUETTE",Offset(1060f,686f))
        put("RITTER",Offset(1260f,686f))
    }

    private val ziele = KatalogBereich.entries.flatMap { bereich ->
        bereich.artikel().filter { it.historisch || it.baukostenRohstoffstandard != null }.map { KatalogZiel(bereich,it) }
    }
    val knoten = (ziele + zentralbankSeite.grund + (grundwaren+Rohstoff.GOLD).map(rohstoffZiele::getValue)).associate { ziel ->
        val id = ziel.eintrag.id
        id to WirtschaftsKnoten(id,plaetze.getValue(id),listOf(WirtschaftsModell(ziel,ziel)))
    }
    val pfeile = buildList {
        add(WirtschaftsPfeil(knoten.getValue("GOLD"),knoten.getValue("MUENZPRAEGER"),WirtschaftsFluss.EINSATZ,null))
        add(WirtschaftsPfeil(knoten.getValue("MUENZPRAEGER"),knoten.getValue("KIPPER_WIGGER"),WirtschaftsFluss.ERTRAG,null))
        for (ziel in ziele) {
            val bau = knoten.getValue(ziel.eintrag.id)
            for (gruppe in ziel.eintrag.rohstoffe) {
                val art = when (gruppe.art) {
                    KatalogRohstoffArt.BAU -> continue
                    KatalogRohstoffArt.FIX -> WirtschaftsFluss.VERSORGUNG
                    KatalogRohstoffArt.VARIABEL -> WirtschaftsFluss.EINSATZ
                    else -> WirtschaftsFluss.ERTRAG
                }
                for ((w,n) in gruppe.mengen) {
                    val ware = knoten.getValue(w.name)
                    add(if (art==WirtschaftsFluss.ERTRAG) WirtschaftsPfeil(bau,ware,art,n)
                        else WirtschaftsPfeil(ware,bau,art,n))
                }
            }
        }
    }
    val metzgerEingang = Sammelpfeil(pfeile.filter { it.nach.id=="METZGER" })
    val produktion = pfeile.filter { it.art!=WirtschaftsFluss.VERSORGUNG && it !in metzgerEingang.wege }
    val versorgung = pfeile.filter { it.art==WirtschaftsFluss.VERSORGUNG }
}
