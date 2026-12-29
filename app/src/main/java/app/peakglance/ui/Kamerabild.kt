package app.peakglance.ui

import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.scale
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.peakglance.Modell
import app.peakglance.kern.Kanten
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.acos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun Kamerabild(modell: Modell, drehung: Int) {
    val context = LocalContext.current
    val besitzer = LocalLifecycleOwner.current
    var kamera by remember { mutableStateOf<Camera?>(null) }
    var vorschau by remember { mutableStateOf<Preview?>(null) }
    val sicht = remember { PreviewView(context).apply { scaleType = PreviewView.ScaleType.FILL_CENTER; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }

    DisposableEffect(besitzer) {
        var anbieter: ProcessCameraProvider? = null
        var weg = false
        val zukunft = ProcessCameraProvider.getInstance(context)
        zukunft.addListener({
            if (weg) return@addListener
            try {
                val a = zukunft.get().also { anbieter = it }
                val v = Preview.Builder().setResolutionSelector(ResolutionSelector.Builder().setAspectRatioStrategy(AspectRatioStrategy(AspectRatio.RATIO_4_3, AspectRatioStrategy.FALLBACK_RULE_AUTO)).build()).build()
                v.surfaceProvider = sicht.surfaceProvider
                a.unbindAll()
                val k = a.bindToLifecycle(besitzer, CameraSelector.DEFAULT_BACK_CAMERA, v)
                optik(k)?.let { modell.optik = it }
                vorschau = v
                kamera = k
            } catch (e: Exception) { modell.hinweis = "Die Kamera startet nicht. Vielleicht nutzt sie gerade eine andere App." }
        }, ContextCompat.getMainExecutor(context))
        modell.foto = {
            sicht.bitmap?.let { b ->
                val s = 1280f / max(b.width, b.height)
                val klein = if (s < 1) b.scale((b.width * s).toInt(), (b.height * s).toInt()) else b
                ByteArrayOutputStream().also { klein.compress(Bitmap.CompressFormat.JPEG, 80, it) }.toByteArray()
            }
        }
        onDispose { weg = true; modell.foto = null; anbieter?.unbindAll() }
    }
    LaunchedEffect(vorschau, drehung) { vorschau?.targetRotation = drehung }
    LaunchedEffect(kamera, modell.zoom) {
        val k = kamera ?: return@LaunchedEffect
        val grenzen = k.cameraInfo.zoomState.value
        val z = modell.zoom.coerceIn(1.0, (grenzen?.maxZoomRatio ?: 1f).toDouble().coerceAtLeast(1.0))
        if (z != modell.zoom) modell.zoom = z
        k.cameraControl.setZoomRatio(z.toFloat())
    }
    LaunchedEffect(kamera, modell) {
        if (kamera == null) return@LaunchedEffect
        while (true) {
            delay(if (modell.eingerastet) 1500 else 500)
            if (!modell.abgleichMoeglich) continue
            // Nur bei ruhiger Hand, sonst passen Bild und Kompass zeitlich nicht zusammen
            val vorher = modell.lage.matrix ?: continue
            delay(120)
            val blick = modell.blick ?: continue
            val bild = sicht.bitmap ?: continue
            delay(60)
            if (winkel(vorher, modell.lage.matrix ?: continue) > 0.8 || blick.breite != bild.width) continue
            val (px, b, h) = withContext(Dispatchers.Default) {
                val s = Kanten.KURZ.toDouble() / min(bild.width, bild.height)
                val b = (bild.width * s).roundToInt()
                val h = (bild.height * s).roundToInt()
                // In Stufen halbieren, sonst flimmern feine Kanten
                var klein = bild
                while (klein.width >= b * 2 && klein.height >= h * 2) klein = klein.scale(klein.width / 2, klein.height / 2)
                klein = klein.scale(b, h)
                Triple(IntArray(b * h).also { klein.getPixels(it, 0, b, 0, 0, b, h) }, b, h)
            }
            modell.gleicheAb(px, b, h, blick)
        }
    }
    AndroidView({ sicht }, Modifier.fillMaxSize())
}

/** Wie weit sich das Gerät zwischen zwei Drehmatrizen bewegt hat, in Grad */
private fun winkel(a: FloatArray, b: FloatArray): Double {
    var spur = 0.0
    for (i in 0..8) spur += a[i] * b[i]
    return Math.toDegrees(acos(((spur - 1) / 2).coerceIn(-1.0, 1.0)))
}

/** Brennweite durch lange Sensorseite. Daraus folgt der Bildwinkel. */
@OptIn(ExperimentalCamera2Interop::class)
private fun optik(k: Camera): Double? {
    val i = Camera2CameraInfo.from(k.cameraInfo)
    val f = i.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: return null
    val s = i.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE) ?: return null
    // Die Vorschau ist 4:3. Ist der Sensor breiter, geht seitlich etwas verloren.
    val lang = minOf(max(s.width, s.height), minOf(s.width, s.height) * 4 / 3)
    return (f / lang).toDouble().takeIf { it in 0.3..3.0 }
}
