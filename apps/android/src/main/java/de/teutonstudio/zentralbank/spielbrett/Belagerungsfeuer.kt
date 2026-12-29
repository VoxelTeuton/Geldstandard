package de.teutonstudio.zentralbank.spielbrett

import de.teutonstudio.zentralbank.grafik.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.atan2
import kotlin.math.hypot

internal const val ROHR_LAENGE = .76f
internal const val ROHR_HOEHE = .48f

internal data class Schussbahn(
    val muendung: BrettPunkt,
    val einschlag: BrettPunkt,
    val kurs: Float,
    val versatz: Float,
)

internal fun schussbahn(
    anfang: BrettPunkt, ende: BrettPunkt, zumAnfang: Boolean, faktor: Float, torAbstand: Float,
): Schussbahn {
    val achse = (ende - anfang).einheit()
    val turm = (anfang + ende) * .5f + achse * (TURM_X * faktor)
    val richtung = if (zumAnfang) achse * -1f else achse
    val ziel = if (zumAnfang) anfang else ende
    val kurs = Math.toDegrees(atan2(-richtung.z, richtung.x).toDouble()).toFloat()
    // Die sechs Zufahrten feuern nacheinander. Jede Station hat einen eigenen Taktbeginn.
    val versatz = (kurs / 360f + ziel.x * .317f + ziel.z * .173f).mod(1f)
    return Schussbahn(turm + richtung * (ROHR_LAENGE * faktor), ziel - richtung * torAbstand, kurs, versatz)
}

/** Reine Darstellung. Ein Zyklus hat keinen Einfluss auf den Belagerungsfortschritt. */
@Composable
internal fun SceneScope.Belagerungsfeuer(
    anfang: BrettPunkt, ende: BrettPunkt, zumAnfang: Boolean, basisHoehe: Float,
    faktor: Float, torAbstand: Float,
) {
    val bahn = remember(anfang, ende, zumAnfang, faktor, torAbstand) {
        schussbahn(anfang, ende, zumAnfang, faktor, torAbstand)
    }
    val weg = bahn.einschlag - bahn.muendung
    Particles(Shader.SIEGE, Position(bahn.muendung.x, basisHoehe + faktor * ROHR_HOEHE, bahn.muendung.z),
        phase = bahn.versatz, range = hypot(weg.x, weg.z), yaw = bahn.kurs)
}
