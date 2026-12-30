package app.peakglance

import app.peakglance.kern.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** Malt ein Kamerabild mit bekannter Blickrichtung und prüft, ob der Abgleich sie wiederfindet. */
class AbgleichTest {
    private val b = 180
    private val h = 390
    private val f = 285.0

    /** Unregelmässige Kette, 10 bis 28 Grad hoch */
    private val berge = FloatArray(Panorama.BREITE) {
        val a = rad(it / 10.0)
        (17 + 5 * sin(5 * a + 1) + 3 * sin(13 * a) + 1.8 * sin(29 * a + 2) + 0.9 * sin(71 * a) + 0.4 * sin(151 * a)).toFloat()
    }

    private fun bild(horizont: FloatArray, m: DoubleArray, verdeckt: Boolean): IntArray {
        val z = Random(7)
        fun farbe(r: Double, g: Double, bl: Double): Int {
            val n = z.nextDouble(-3.0, 3.0)
            fun k(v: Double) = (v + n).toInt().coerceIn(0, 255)
            return (255 shl 24) or (k(r) shl 16) or (k(g) shl 8) or k(bl)
        }
        val fels = DoubleArray(b * h) { z.nextDouble(-28.0, 28.0) }
        return IntArray(b * h) { i ->
            val x = i % b
            val y = i / b
            val rx = (x - b / 2.0) / f
            val ry = (h / 2.0 - y) / f
            val v = DoubleArray(3) { m[6 + it] + m[it] * rx + m[3 + it] * ry }
            val l = hypot(hypot(v[0], v[1]), v[2])
            val az = norm360(grad(atan2(v[0], v[1])))
            val w = grad(asin(v[2] / l))
            when {
                // Person rechts, Tannen unten, dunkler Rahmen oben
                verdeckt && x > 135 - (y % 40) / 8 && y > 120 -> farbe(120.0, 30.0, 40.0)
                verdeckt && y > 215 - 45 * abs(sin(x * 0.21)) -> farbe(20.0 + fels[i] / 2, 35.0, 40.0)
                verdeckt && y < 12 -> farbe(15.0, 20.0, 30.0)
                w > horizont[(az * 10).toInt() % 3600] -> farbe(110.0 - y * 0.05, 215.0, 245.0)
                // Beschneiter Fels unter blauem Himmel, wenig Kontrast wie im echten Winterbild
                else -> farbe(150 + fels[i], 200 + fels[i], 222 + fels[i])
            }
        }
    }

    private fun pruefe(horizont: FloatArray, echt: Double, kompass: Double, verdeckt: Boolean) =
        Abgleich.suche(Kanten(bild(horizont, Blick.matrix(echt, 7.5), verdeckt), b, h), horizont, Blick.matrix(kompass, 6.0), f, -60.0, 60.0)

    @Test fun `findet die Richtung trotz falschem Kompass`() {
        for ((echt, kompass) in listOf(164.0 to 186.0, 20.0 to 350.0, 250.0 to 251.0, 90.0 to 45.0)) for (verdeckt in listOf(false, true)) {
            val t = pruefe(berge, echt, kompass, verdeckt)
            println("Abgleich $echt/$kompass verdeckt=$verdeckt: ${t.azimut} ${t.neigung} Güte ${t.guete} zweite ${t.zweite}")
            assertTrue("nicht eindeutig", t.eindeutig)
            assertEquals(drehung(kompass, echt), t.azimut, 0.7)
            assertEquals(1.5, t.neigung, 0.7)
        }
    }

    @Test fun `rastet ohne passende Berge nicht ein`() {
        val flach = pruefe(FloatArray(Panorama.BREITE) { 2f }, 100.0, 120.0, false)
        assertFalse("flacher Horizont", flach.eindeutig)
        val z = Random(3)
        for (n in 1..60) {
            // Zimmer: glatte Wände mit Kanten in allen Richtungen
            val kanten = List(9) { Triple(z.nextDouble(-1.0, 1.0), z.nextDouble(-1.0, 1.0), z.nextDouble(-150.0, 150.0)) to z.nextInt(-45, 45) }
            val px = IntArray(b * h) { i ->
                val c = (130 + kanten.sumOf { (k, w) -> if (k.first * (i % b - b / 2) + k.second * (i / b - h / 2) > k.third) w else 0 }).coerceIn(0, 255)
                (255 shl 24) or (c shl 16) or (c shl 8) or c
            }
            val t = Abgleich.suche(Kanten(px, b, h), berge, Blick.matrix(n * 30.0, 0.0), f, -60.0, 60.0)
            if (t.guete > 0.24 && t.guete > 1.4 * t.zweite) println("Zimmer $n: Güte ${t.guete} zweite ${t.zweite}")
            assertFalse("Zimmer $n", t.eindeutig)
        }
    }

    @Test fun `mehrere Blickrichtungen zusammen genuegen`() {
        val klar = Treffer(0.0, 0.0, 0.7, 0.2)
        val knapp = Treffer(0.0, 0.0, 0.5, 0.4)
        val nichts = Treffer(0.0, 0.0, 0.2, 0.2)
        Einrasten().run { assertFalse(pruefe(klar, 25.0, 60.0)); assertTrue(pruefe(klar, 26.0, 60.0)) }
        Einrasten().run { assertFalse(pruefe(klar, 25.0, 60.0)); assertFalse(pruefe(klar, -10.0, 60.0)) }
        // Dasselbe Bild immer wieder beweist nichts, ein Schwenk schon
        Einrasten().run { repeat(10) { assertFalse(pruefe(knapp, 25.0, 60.0)) } ; assertTrue(pruefe(knapp, 26.0, 70.0)) }
        Einrasten().run { pruefe(knapp, 25.0, 60.0); repeat(3) { assertFalse(pruefe(nichts, 25.0, 65.0)) }; assertFalse(pruefe(knapp, 25.0, 80.0)) }
    }

    @Test fun `Drehen entspricht der Kompasskorrektur`() =
        assertArrayEquals(Blick.matrix(125.0, 8.0), Abgleich.dreh(Blick.matrix(110.0, 8.0), 15.0), 1e-9)
}
