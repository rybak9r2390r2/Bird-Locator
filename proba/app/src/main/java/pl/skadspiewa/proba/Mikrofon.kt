package pl.skadspiewa.proba

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.os.Build
import android.os.SystemClock
import java.util.Locale

/** Nagrywa dwa kanały z wybranego wejścia i oddaje je kawałkami po [OKNO] próbek, co [KROK]. */
class Mikrofon(
    private val zrodlo: Int,
    private val ramka: (FloatArray, FloatArray, Long) -> Unit,
    private val blad: (String) -> Unit,
    /** Od mikrofonu prawego kanału do mikrofonu lewego, w układzie telefonu, w metrach. */
    private val mikrofony: (Wektor?) -> Unit,
) : Thread("mikrofon") {
    @Volatile private var dziala = true
    @Volatile var opis = ""; private set

    fun zakoncz() { dziala = false }

    @SuppressLint("MissingPermission") // zgodę sprawdza MainActivity przed uruchomieniem
    override fun run() {
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_URGENT_AUDIO)
        var rec: AudioRecord? = null
        try {
            val min = AudioRecord.getMinBufferSize(FS, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_FLOAT)
            rec = AudioRecord.Builder().setAudioSource(zrodlo)
                .setAudioFormat(AudioFormat.Builder().setSampleRate(FS).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).setEncoding(AudioFormat.ENCODING_PCM_FLOAT).build())
                .setBufferSizeInBytes(maxOf(min * 2, FS * 2 * 4 / 2)).build()
            check(rec.state == AudioRecord.STATE_INITIALIZED) { "nie otwarto" }
            val id = rec.audioSessionId
            val efekty = listOfNotNull(
                if (AutomaticGainControl.isAvailable()) AutomaticGainControl.create(id) else null,
                if (NoiseSuppressor.isAvailable()) NoiseSuppressor.create(id) else null,
                if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(id) else null,
            )
            for (e in efekty) runCatching { e.enabled = false }
            rec.startRecording()
            check(rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "nie nagrywa" }
            val l = FloatArray(OKNO); val r = FloatArray(OKNO)
            val b = FloatArray(KROK * 2)
            val ts = AudioTimestamp()
            var probek = 0L
            var pusto = 0
            while (dziala) {
                var n = 0
                while (n < b.size && dziala) {
                    val q = rec.read(b, n, b.size - n, AudioRecord.READ_BLOCKING)
                    check(q >= 0) { "odczyt $q" }
                    if (q == 0) check(++pusto < 1000) { "brak dźwięku" }
                    n += q
                }
                if (!dziala) break
                System.arraycopy(l, KROK, l, 0, OKNO - KROK)
                System.arraycopy(r, KROK, r, 0, OKNO - KROK)
                for (i in 0 until KROK) { l[OKNO - KROK + i] = b[2 * i]; r[OKNO - KROK + i] = b[2 * i + 1] }
                probek += KROK
                // Po obróceniu telefonu niektóre modele zmieniają mikrofony, więc pytamy co ok. 2 sekundy.
                if (probek % (KROK * 47L) == KROK.toLong()) { opis = opisz(rec); mikrofony(polozenie(rec)) }
                // Chwila w środku okna, w tym samym zegarze co czujnik obrotu.
                val koniec = if (rec.getTimestamp(ts, AudioTimestamp.TIMEBASE_BOOTTIME) == AudioRecord.SUCCESS)
                    ts.nanoTime + (probek - ts.framePosition) * 1_000_000_000L / FS else SystemClock.elapsedRealtimeNanos()
                if (probek >= OKNO + FS / 5) ramka(l, r, koniec - OKNO / 2 * 1_000_000_000L / FS)
            }
            for (e in efekty) e.release()
        } catch (e: Exception) {
            if (dziala) blad("${e.javaClass.simpleName} ${e.message}")
        } finally {
            runCatching { rec?.stop() }
            rec?.release()
        }
    }

    private fun opisz(rec: AudioRecord): String {
        if (Build.VERSION.SDK_INT < 28) return "brak danych o mikrofonach"
        return runCatching {
            rec.activeMicrophones.joinToString("; ") {
                val p = it.position
                String.format(Locale.US, "mik %d (%.3f %.3f %.3f) kan %s", it.id, p.x, p.y, p.z, it.channelMapping.joinToString(",") { k -> "${k.first}:${k.second}" })
            }
        }.getOrDefault("brak danych o mikrofonach")
    }

    private fun polozenie(rec: AudioRecord): Wektor? {
        if (Build.VERSION.SDK_INT < 28) return null
        return runCatching {
            fun kanal(k: Int) = rec.activeMicrophones.filter { m -> m.channelMapping.any { it.first == k } }.singleOrNull()?.position
            val l = kanal(0) ?: return null; val r = kanal(1) ?: return null
            // Nieznane położenie telefon oznacza ogromną ujemną liczbą.
            if (listOf(l.x, l.y, l.z, r.x, r.y, r.z).any { it < -1 || it > 1 }) null
            else doubleArrayOf((l.x - r.x).toDouble(), (l.y - r.y).toDouble(), (l.z - r.z).toDouble())
        }.getOrNull()
    }

    companion object {
        val WEJSCIA = listOf(
            "bez obróbki" to MediaRecorder.AudioSource.UNPROCESSED,
            "kamera" to MediaRecorder.AudioSource.CAMCORDER,
            "rozpoznawanie" to MediaRecorder.AudioSource.VOICE_RECOGNITION,
            "zwykłe" to MediaRecorder.AudioSource.MIC,
        )
    }
}
