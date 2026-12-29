package de.teutonstudio.zentralbank.spielui

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlinx.serialization.json.*
import org.junit.Assert.*
import org.junit.Test

class MuenzbaustelleTest {
    @Test fun dasDachBleibtBeiJederWiederholungGedeckt() {
        assertEquals(0f, bauzeit(0f,16f))
        assertEquals(4f, bauzeit(4f,16f))
        assertEquals(8f, bauzeit(8f,16f))
        assertEquals(15.5f, bauzeit(15.5f,16f))
        assertEquals(8f, bauzeit(16f,16f))
        assertEquals(9f, bauzeit(33f,16f))
    }

    @Test fun arbeiterUndHebezeugBewegenSichImSelbenClip() {
        val bewegt = bewegteTeile("muenzbaustelle")
        assertTrue(bewegt.count { it.startsWith("Handwerker") || it.startsWith("Träger") } >= 20)
        assertTrue(bewegt.containsAll(listOf("Münzschild","Dachziegel","Lastenaufzug","Seilwinde")))
    }

    @Test fun zentralbankMitZweiKraenenUndBaukolonnen() {
        val bewegt = bewegteTeile("zentralbankbaustelle")
        assertTrue(bewegt.count { it.startsWith("Handwerker") } >= 40)
        assertTrue(bewegt.count { it.startsWith("Träger") } >= 8)
        assertTrue(bewegt.containsAll(listOf("Mauerlage","Kuppelsockel","Laufkatze","Bankkuppel",
            "Banksiegel","Steinpalette","Quader","Seilwinde")))
    }

    private fun bewegteTeile(modell: String): Set<String> {
        val bytes = File("src/main/assets/tutorial/$modell.glb").readBytes()
        val laenge = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt(12)
        val glb = Json.parseToJsonElement(String(bytes,20,laenge,Charsets.UTF_8)).jsonObject
        val clip = glb.getValue("animations").jsonArray.single().jsonObject
        val namen = glb.getValue("nodes").jsonArray.map { it.jsonObject.getValue("name").jsonPrimitive.content }
        val bewegt = clip.getValue("channels").jsonArray.map {
            namen[it.jsonObject.getValue("target").jsonObject.getValue("node").jsonPrimitive.int]
        }.toSet()
        val dauer = clip.getValue("samplers").jsonArray.maxOf {
            val index = it.jsonObject.getValue("input").jsonPrimitive.int
            glb.getValue("accessors").jsonArray[index].jsonObject.getValue("max").jsonArray.single().jsonPrimitive.float
        }
        assertEquals(16f, dauer)
        return bewegt
    }
}
