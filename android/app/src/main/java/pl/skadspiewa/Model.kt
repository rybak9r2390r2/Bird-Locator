package pl.skadspiewa

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Rozpoznawanie głosów i lista ptaków prawdopodobnych w danym miejscu i tygodniu (modele BirdNET). */
interface Model {
    /** 3 sekundy dźwięku, 32 kHz. */
    fun glos(x: FloatArray): FloatArray
    /** [tydzien] od 1 do 48, po cztery w miesiącu. */
    fun miejsce(szer: Double, dlug: Double, tydzien: Int): FloatArray
}

class ModelOnnx(glos: java.nio.ByteBuffer, miejsce: java.nio.ByteBuffer, watki: Int = 2) : Model {
    private val srod = OrtEnvironment.getEnvironment()
    private val sGlos = srod.createSession(glos, OrtSession.SessionOptions().apply { setIntraOpNumThreads(watki) })
    private val sMiejsce = srod.createSession(miejsce, OrtSession.SessionOptions().apply { setIntraOpNumThreads(1) })

    private fun licz(s: OrtSession, x: FloatArray, wynik: String): FloatArray =
        OnnxTensor.createTensor(srod, FloatBuffer.wrap(x), longArrayOf(1, x.size.toLong())).use { t ->
            s.run(mapOf("input" to t), setOf(wynik)).use { r ->
                val b = (r[0] as OnnxTensor).floatBuffer
                FloatArray(b.remaining()).also { b.get(it) }
            }
        }

    override fun glos(x: FloatArray) = licz(sGlos, x, "predictions")
    override fun miejsce(szer: Double, dlug: Double, tydzien: Int) = licz(sMiejsce, floatArrayOf(szer.toFloat(), dlug.toFloat(), tydzien.toFloat()), "probabilities")
}

/** 48 kHz na 32 kHz: dwie próbki z każdych trzech, z filtrem do 15,5 kHz. */
object Zageszczanie {
    private const val POL = 24
    private val f = Array(2) { q ->
        val d = q * .5; val c = .97 * 2 / 3
        val k = DoubleArray(2 * POL + 1) { val t = it - POL - d; val a = PI * t * c; (if (abs(a) < 1e-9) 1.0 else sin(a) / a) * if (abs(t) > POL) 0.0 else .5 + .5 * cos(PI * t / POL) }
        val s = k.sum(); FloatArray(k.size) { (k[it] / s).toFloat() }
    }

    fun do32(x: FloatArray): FloatArray = FloatArray(x.size * 2 / 3) { i ->
        val c = i / 2 * 3 + i % 2; val k = f[i % 2]
        var v = 0f
        for (j in maxOf(-POL, -c)..minOf(POL, x.size - 1 - c)) v += x[c + j] * k[j + POL]
        v
    }
}
