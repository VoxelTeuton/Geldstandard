package de.teutonstudio.zentralbank.spielbrett

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class KartenDrehungTest {
    @Test fun schnelleDrehschritteZaehlenAuchBeimWechselDerAnsicht() = runBlocking {
        val status = BetrachtungsTransformationsStatus(BetrachtungsTransformation(azimutGrad = 345f))
        val kamera = KartenDrehung(status, this)
        kamera.schritt(nachRechts = true)
        kamera.schritt(nachRechts = true)
        kamera.abschliessen()
        assertEquals(15f, kamera.winkel, .001f)
        kamera.schritt(nachRechts = false)
        kamera.abschliessen()
        assertEquals(0f, kamera.winkel, .001f)
    }

    @Test fun neigungBleibtImBereichDesBretts() = runBlocking {
        val kamera = KartenDrehung(BetrachtungsTransformationsStatus(), this)
        kamera.neige(steiler = true)
        assertEquals(53f, kamera.neigung, .001f)
        repeat(10) { kamera.neige(steiler = true) }
        assertEquals(82f, kamera.neigung, .001f)
        repeat(10) { kamera.neige(steiler = false) }
        assertEquals(8f, kamera.neigung, .001f)
    }

    @Test fun karteBleibtBeimDrehenUndZoomenSenkrecht() = runBlocking {
        val status = BetrachtungsTransformationsStatus(BetrachtungsTransformation(neigungGrad = 90f))
        val kamera = KartenDrehung(status, this)
        kamera.neige(steiler = false)
        kamera.schritt(nachRechts = false)
        kamera.abschliessen()
        kamera.zoome(naeher = true)
        assertEquals(90f, kamera.neigung, .001f)
        assertEquals(345f, kamera.winkel, .001f)
        assertEquals(1.25f, kamera.zoom, .001f)
        kamera.zoome(naeher = false)
        assertEquals(1f, kamera.zoom, .001f)
    }

    @Test fun zoomFolgtDerSichtbarenGrenzeDerSzene() = runBlocking {
        val status = BetrachtungsTransformationsStatus()
        val kamera = KartenDrehung(status, this)
        kamera.zoomGrenze = 12f
        repeat(20) { kamera.zoome(naeher = true) }
        assertEquals(12f, status.zoom, .001f)
        kamera.zoomGrenze = 10f
        assertEquals(10f, kamera.zoom, .001f)
        kamera.zoome(naeher = false)
        assertEquals(8f, status.zoom, .001f)
        repeat(20) { kamera.zoome(naeher = false) }
        assertEquals(BetrachtungsTransformation.MIN_ZOOM, status.zoom, .001f)
    }
}
