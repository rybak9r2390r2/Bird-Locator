package pl.skadspiewa.proba

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.os.Handler
import android.os.Looper
import android.util.Size
import android.view.Surface
import android.view.TextureView

/** Podgląd z tylnej kamery na cały ekran. [ogniskowa] mówi, ile pikseli ekranu przypada na tangens kąta. */
class Kamera(context: Context, private val widok: TextureView) : TextureView.SurfaceTextureListener {
    private val menedzer = context.getSystemService(CameraManager::class.java)!!
    private val watek = Handler(Looper.getMainLooper())
    private var aparat: CameraDevice? = null
    private var rozmiar = Size(1280, 720)
    private var naPiksel = 0f
    private var wlaczona = false
    var ogniskowa = 0f; private set
    var opis = "brak"; private set

    init { widok.surfaceTextureListener = this }

    fun start() { wlaczona = true; if (widok.isAvailable) otworz() }
    fun stop() { wlaczona = false; aparat?.close(); aparat = null }

    @SuppressLint("MissingPermission")
    private fun otworz() {
        if (aparat != null || !wlaczona) return
        try {
            val id = menedzer.cameraIdList.firstOrNull { menedzer.getCameraCharacteristics(it)[CameraCharacteristics.LENS_FACING] == CameraCharacteristics.LENS_FACING_BACK } ?: return
            val c = menedzer.getCameraCharacteristics(id)
            val rozmiary = c[CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP]!!.getOutputSizes(SurfaceTexture::class.java)
            rozmiar = rozmiary.filter { it.width <= 1920 && it.height <= 1088 && it.width * 9 == it.height * 16 }.maxByOrNull { it.width }
                ?: rozmiary.filter { it.width <= 1920 }.maxBy { it.width * it.height }
            val matryca = c[CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE]!!
            val cala = c[CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE]!!
            val czynna = c[CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE]!!
            val f = c[CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS]!![0]
            val sz = matryca.width * czynna.width() / cala.width
            val wy = matryca.height * czynna.height() / cala.height
            // Podgląd to największy wycinek matrycy o swoich proporcjach.
            naPiksel = f * maxOf(rozmiar.width / sz, rozmiar.height / wy)
            opis = "f %.2f mm, %.2f x %.2f mm, %s".format(java.util.Locale.US, f, sz, wy, rozmiar)
            dopasuj()
            menedzer.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(d: CameraDevice) { if (!wlaczona) { d.close(); return }; aparat = d; podglad(d) }
                override fun onDisconnected(d: CameraDevice) { d.close(); aparat = null }
                override fun onError(d: CameraDevice, e: Int) { d.close(); aparat = null; opis = "błąd $e" }
            }, watek)
        } catch (e: Exception) { opis = "błąd ${e.javaClass.simpleName}" }
    }

    @Suppress("DEPRECATION")
    private fun podglad(d: CameraDevice) {
        val t = widok.surfaceTexture ?: return
        t.setDefaultBufferSize(rozmiar.width, rozmiar.height)
        val s = Surface(t)
        val zadanie = d.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(s)
            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
            // Stabilizacja przesuwa obraz względem telefonu, a paski liczą się z ustawienia telefonu.
            set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE_OFF)
        }
        d.createCaptureSession(listOf(s), object : CameraCaptureSession.StateCallback() {
            override fun onConfigured(k: CameraCaptureSession) { runCatching { k.setRepeatingRequest(zadanie.build(), null, watek) } }
            override fun onConfigureFailed(k: CameraCaptureSession) { opis = "błąd podglądu" }
        }, watek)
    }

    /** Wypełnia ekran bez zniekształceń (ekran jest na stałe pionowy, obraz kamery leży na boku). */
    private fun dopasuj() {
        val w = widok.width.toFloat(); val h = widok.height.toFloat()
        if (w == 0f || naPiksel == 0f) return
        val s = maxOf(w / rozmiar.height, h / rozmiar.width)
        ogniskowa = naPiksel * s
        widok.setTransform(Matrix().apply { setScale(rozmiar.height * s / w, rozmiar.width * s / h, w / 2, h / 2) })
    }

    override fun onSurfaceTextureAvailable(t: SurfaceTexture, w: Int, h: Int) = otworz()
    override fun onSurfaceTextureSizeChanged(t: SurfaceTexture, w: Int, h: Int) = dopasuj()
    override fun onSurfaceTextureDestroyed(t: SurfaceTexture): Boolean { aparat?.close(); aparat = null; return true }
    override fun onSurfaceTextureUpdated(t: SurfaceTexture) {}
}
