package app.peakglance.kern

import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/** Kanten eines kleinen Kamerabilds. Durchsichtige Bildpunkte gelten als unbekannt. */
class Kanten(argb: IntArray, val breite: Int, val hoehe: Int) {
    /** Je Bildpunkt Gefälle nach rechts und unten für Rot, Grün, Blau */
    internal val gx = FloatArray(argb.size * 3)
    internal val gy = FloatArray(argb.size * 3)
    /** Mittlere Unruhe im Streifen darüber. Himmel ist glatt, Wald und Fels sind es nicht. */
    internal val darueber = FloatArray(argb.size)
    /** Dasselbe viel weiter hinauf. Zeigt, ob über der Linie noch Berg steht. Ein Seil quer durchs Bild fällt kaum ins Gewicht. */
    internal val weitDarueber = FloatArray(argb.size)
    internal val bekannt = BooleanArray(argb.size)

    init {
        val b = breite
        val glatt = FloatArray(argb.size * 3)
        val unruhe = FloatArray(argb.size)
        for (y in 1 until hoehe - 1) for (x in 1 until b - 1) {
            val i = y * b + x
            var r = 0; var g = 0; var bl = 0; var voll = true
            for (dy in -1..1) for (dx in -1..1) {
                val c = argb[i + dy * b + dx]
                r += c shr 16 and 255; g += c shr 8 and 255; bl += c and 255
                if (c ushr 24 < 250) voll = false
            }
            glatt[i * 3] = r / 9f; glatt[i * 3 + 1] = g / 9f; glatt[i * 3 + 2] = bl / 9f
            bekannt[i] = voll
        }
        for (y in 2 until hoehe - 2) for (x in 2 until b - 2) {
            val i = y * b + x
            bekannt[i] = bekannt[i] && argb[i - 2] ushr 24 >= 250 && argb[i + 2] ushr 24 >= 250 && argb[i - 2 * b] ushr 24 >= 250 && argb[i + 2 * b] ushr 24 >= 250
            var s = 0f
            for (k in 0..2) {
                val h = (glatt[(i + 1) * 3 + k] - glatt[(i - 1) * 3 + k]) / 2
                val v = (glatt[(i + b) * 3 + k] - glatt[(i - b) * 3 + k]) / 2
                gx[i * 3 + k] = h; gy[i * 3 + k] = v
                s += h * h + v * v
            }
            unruhe[i] = min(sqrt(s), 20f)
        }
        for (y in RAND_OBEN until hoehe) for (x in 0 until b) {
            var s = 0f
            for (t in 4..12 step 2) s += unruhe[(y - t) * b + x]
            darueber[y * b + x] = s / 5
        }
        for (x in 0 until b) {
            val summe = FloatArray(hoehe + 1)
            val zahl = IntArray(hoehe + 1)
            for (y in 0 until hoehe) {
                val i = y * b + x
                summe[y + 1] = summe[y] + if (bekannt[i]) min(unruhe[i], 8f) else 0f
                zahl[y + 1] = zahl[y] + if (bekannt[i]) 1 else 0
            }
            for (y in RAND_OBEN until hoehe) {
                val von = max(0, y - WEIT)
                val n = zahl[y - 4] - zahl[von]
                weitDarueber[y * b + x] = if (n < 5) 0f else (summe[y - 4] - summe[von]) / n
            }
        }
    }

    companion object {
        /** So lang soll die kurze Bildseite sein */
        const val KURZ = 180
        internal const val RAND_OBEN = 12
        private const val WEIT = 60
    }
}

/**
 * Wie weit die Einblendung zu drehen und zu heben ist, damit die berechnete Berglinie auf der im Bild liegt.
 * [zweite] ist die Güte der besten Lage, die deutlich daneben liegt.
 */
class Treffer(val azimut: Double, val neigung: Double, val guete: Double, val zweite: Double) {
    /** Klar besser als jede andere Lage. Bei flachem Horizont oder im Zimmer trifft das nicht zu. */
    val eindeutig get() = (guete >= 0.36 && guete >= zweite * 1.7) || (guete >= 0.24 && guete >= zweite * 2.5)
    /** Genügt, um eine schon gefundene Lage nachzustellen */
    val haelt get() = guete >= 0.22 && guete >= zweite * 1.25
    /** Für sich allein zu wenig, zusammen mit anderen Blickrichtungen aber aussagekräftig */
    val wahrscheinlich get() = eindeutig || (guete >= 0.35 && guete >= zweite * 1.2)
}

/** Entscheidet, wann genug Bilder dieselbe Korrektur ergeben. */
class Einrasten {
    private class Fund(val korrektur: Double, val richtung: Double, val eindeutig: Boolean)
    private val funde = ArrayDeque<Fund>()

    /** [korrektur] des Kompasses laut [t], [richtung] der Kamera laut Kompass. Wahr, wenn sie gilt. */
    fun pruefe(t: Treffer, korrektur: Double, richtung: Double): Boolean {
        // Unscharfe Bilder zwischendurch zählen nicht, widersprechende werfen die alten hinaus
        if (!t.wahrscheinlich) { if (funde.isNotEmpty()) funde.removeFirst(); return false }
        funde.removeAll { abs(drehung(it.korrektur, korrektur)) > 4 }
        funde += Fund(korrektur, richtung, t.eindeutig)
        if (funde.size > 6) funde.removeFirst()
        if (t.eindeutig && funde.count { it.eindeutig && abs(drehung(it.korrektur, korrektur)) < 2 } >= 2) return true
        // Derselbe Zufall trifft nicht in mehreren Richtungen zu
        return funde.size >= 3 && funde.maxOf { abs(drehung(it.richtung, richtung)) } >= 8
    }

    fun leere() = funde.clear()
}

/** Sucht die berechnete Berglinie im Kamerabild. Der Kompass gibt nur vor, wo ungefähr. */
object Abgleich {
    private const val HOECHSTENS = 5.0 // Grad Neigung

    /** [m] und [f] gelten für das kleine Bild. Gesucht wird die Drehung [von] bis [bis] Grad. */
    fun suche(k: Kanten, horizont: FloatArray, m: DoubleArray, f: Double, von: Double, bis: Double): Treffer {
        val weit = max(3, (rad(HOECHSTENS) * f).roundToInt())
        val s = Suche(k, horizont, f)
        val schritte = ((bis - von) / GROB).roundToInt()
        val guete = DoubleArray(schritte + 1)
        val hub = IntArray(schritte + 1)
        for (i in 0..schritte) { guete[i] = s.beste(dreh(m, von + i * GROB), -weit, weit, 2); hub[i] = s.hub }
        val i = guete.indices.maxBy { guete[it] }
        val zweite = guete.indices.filter { abs(it - i) * GROB > 4 }.maxOfOrNull { guete[it] } ?: 0.0
        // Fein nachstellen, jetzt mit wenig Spielraum
        var bestAz = von + i * GROB
        var bestHub = hub[i]
        var best = -1.0
        for (j in -10..10) {
            val az = von + i * GROB + j * 0.1
            val g = s.beste(dreh(m, az), hub[i] - 3, hub[i] + 3, 1)
            if (g > best) { best = g; bestAz = az; bestHub = s.hub }
        }
        // Zuletzt die Höhe allein nach der Kante. Die Himmelsprüfung schöbe die Linie sonst etwas nach oben.
        s.beste(dreh(m, bestAz), bestHub - 2, bestHub + 5, 0, 0.3f)
        bestHub = s.hub
        val y = s.mitteY - k.hoehe / 2.0
        return Treffer(bestAz, grad(atan((y + bestHub) / f) - atan(y / f)), guete[i], max(0.0, zweite))
    }

    private const val GROB = 0.5

    /** Dreht den Blick um [az] Grad nach rechts, wie [Blick.ausSensor] es mit der Korrektur tut. */
    fun dreh(m: DoubleArray, az: Double): DoubleArray {
        val c = cos(rad(az))
        val s = sin(rad(az))
        return DoubleArray(9) { i ->
            val z = i / 3 * 3
            when (i % 3) { 0 -> m[z] * c + m[z + 1] * s; 1 -> -m[z] * s + m[z + 1] * c; else -> m[z + 2] }
        }
    }

    private class Suche(val k: Kanten, horizont: FloatArray, val f: Double) {
        private val n = Panorama.BREITE / SCHRITT
        private val e = DoubleArray(n)
        private val nord = DoubleArray(n)
        private val u = DoubleArray(n)
        private val px = FloatArray(n)
        private val py = FloatArray(n)
        private val spalte = IntArray(n)
        private val zeile = FloatArray(n)
        private val nx = FloatArray(n)
        private val ny = FloatArray(n)
        private val gewicht = FloatArray(n)
        private var kante = FloatArray(0)
        var hub = 0
        var mitteY = 0.0

        init {
            for (i in 0 until n) {
                val a = rad(i * SCHRITT.toDouble() / Panorama.PRO_GRAD)
                val w = rad(horizont[i * SCHRITT].toDouble())
                e[i] = sin(a) * cos(w); nord[i] = cos(a) * cos(w); u[i] = sin(w)
            }
        }

        /** Beste Güte über alle Höhenlagen [von] bis [bis], in Bildpunkten nach unten. */
        fun beste(m: DoubleArray, von: Int, bis: Int, spiel: Int, strafe: Float = 2f): Double {
            val b = k.breite
            val h = k.hoehe
            for (i in 0 until n) {
                val t = m[6] * e[i] + m[7] * nord[i] + m[8] * u[i]
                if (t < 0.3) { px[i] = Float.NaN; continue }
                px[i] = (b / 2.0 + f * (m[0] * e[i] + m[1] * nord[i] + m[2] * u[i]) / t).toFloat()
                py[i] = (h / 2.0 - f * (m[3] * e[i] + m[4] * nord[i] + m[5] * u[i]) / t).toFloat()
            }
            var zahl = 0
            var summeY = 0.0
            for (i in 0 until n) {
                val v = if (i == 0) n - 1 else i - 1
                val w = if (i == n - 1) 0 else i + 1
                val x = px[i]
                if (x.isNaN() || px[v].isNaN() || px[w].isNaN() || x < 2 || x >= b - 3) continue
                val tx = (px[w] - px[v]) / 2
                val ty = (py[w] - py[v]) / 2
                val l = hypot(tx, ty)
                if (l < 1e-3f) continue
                spalte[zahl] = x.roundToInt(); zeile[zahl] = py[i]
                nx[zahl] = -ty / l; ny[zahl] = tx / l; gewicht[zahl] = min(l, 3f)
                summeY += py[i]
                zahl++
            }
            if (zahl < 8) return 0.0
            mitteY = summeY / zahl

            // Kante quer zur Berglinie je Punkt und Höhenlage
            val lagen = bis - von + 1 + 2 * spiel
            if (kante.size < lagen * zahl) kante = FloatArray(lagen * zahl)
            for (l in 0 until lagen) for (j in 0 until zahl) {
                val y = (zeile[j] + von - spiel + l).roundToInt()
                kante[l * zahl + j] = if (y < Kanten.RAND_OBEN || y >= h - 3) 0f else {
                    val o = (y * b + spalte[j]) * 3
                    var s = 0f
                    for (c in 0..2) { val g = k.gx[o + c] * nx[j] + k.gy[o + c] * ny[j]; s += g * g }
                    sqrt(s)
                }
            }
            var best = -1.0
            for (d in von..bis) {
                var summe = 0.0
                var gross = 0.0
                for (j in 0 until zahl) {
                    val y = (zeile[j] + d).roundToInt()
                    if (y < Kanten.RAND_OBEN || y >= h - 3) continue
                    val o = y * b + spalte[j]
                    if (!k.bekannt[o]) continue
                    // Je weiter die Kante neben der Linie liegt, desto weniger zählt sie, auch wenn sie stark ist
                    var staerkste = -0.6f
                    for (t in -spiel..spiel) {
                        val s = ((kante[(d - von + spiel + t) * zahl + j] - strafe * k.darueber[o]) / 6).coerceAtMost(1f)
                        staerkste = max(staerkste, if (s > 0) s * (1 - 0.45f * abs(t)) else s)
                    }
                    if (strafe > 1) staerkste = max(-0.6f, staerkste - 0.3f * max(0f, k.weitDarueber[o] - 1.5f))
                    summe += staerkste * gewicht[j]
                    gross += gewicht[j]
                }
                val g = summe / max(gross, 0.35 * b)
                if (g > best) { best = g; hub = d }
            }
            return best
        }
    }

    private const val SCHRITT = 3
}
