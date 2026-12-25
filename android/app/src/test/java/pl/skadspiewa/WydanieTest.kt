package pl.skadspiewa

import java.net.ServerSocket
import java.util.concurrent.atomic.AtomicInteger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Aplikacja pyta prawdziwy (choć najprostszy) serwer na tym komputerze, tak jak na telefonie pyta stronę. */
class WydanieTest {
    private val pytania = AtomicInteger()
    @Volatile private var naglowki = ""

    private fun strona(stan: String, tresc: String, co: (String) -> Unit) = ServerSocket(0).use { s ->
        Thread {
            while (true) (runCatching { s.accept() }.getOrNull() ?: return@Thread).use { g ->
                val r = g.getInputStream().bufferedReader()
                naglowki = generateSequence { r.readLine()?.takeIf { it.isNotEmpty() } }.joinToString("\n"); pytania.incrementAndGet()
                g.getOutputStream().write("HTTP/1.1 $stan\r\nContent-Length: ${tresc.toByteArray().size}\r\nConnection: close\r\n\r\n$tresc".toByteArray())
            }
        }.apply { isDaemon = true }.start()
        co("http://127.0.0.1:${s.localPort}/wersja.txt")
    }

    private fun Wydanie.poczekaj() = apply { for (i in 1..400) { if (!trwa) return@apply; Thread.sleep(25) }; error("Sprawdzanie się nie skończyło") }

    @Test fun `mowi o nowszej wersji i nie zdradza modelu telefonu`() = strona("200 OK", "5\n") { u ->
        val w = Wydanie(4, u); w.sprawdz(); w.poczekaj()
        assertTrue(w.jestNowsze); assertEquals("Masz wersję 4. Na stronie jest już nowsza.", w.opis)
        assertTrue(naglowki, "User-Agent: skad-spiewa" in naglowki && "Dalvik" !in naglowki && "Java/" !in naglowki)
    }

    @Test fun `milczy, gdy na stronie jest ta sama albo starsza wersja`() {
        for (n in listOf("4", "3\r\n")) strona("200 OK", n) { u ->
            val w = Wydanie(4, u); w.sprawdz(); w.poczekaj()
            assertFalse(w.jestNowsze); assertEquals("Masz wersję 4. To najnowsza.", w.opis)
        }
    }

    @Test fun `nie zgaduje, gdy strona odpowiada czyms innym albo wcale`() {
        fun nicNieWie(u: String) { val w = Wydanie(4, u); w.sprawdz(); w.poczekaj(); assertNull(w.najnowsze); assertFalse(w.jestNowsze); assertTrue(w.opis, "Nie udało się" in w.opis) }
        strona("404 Not Found", "99", ::nicNieWie)
        strona("200 OK", "<html>Zaloguj się do Wi-Fi 99</html>", ::nicNieWie)
        strona("200 OK", "", ::nicNieWie)
        nicNieWie("http://127.0.0.1:${ServerSocket(0).use { it.localPort }}/wersja.txt") // nikt nie odpowiada
    }

    @Test fun `nie pyta w kolko, ale po nieudanej probie pyta znowu`() {
        strona("200 OK", "4") { u ->
            val w = Wydanie(4, u); repeat(3) { w.sprawdz(); w.poczekaj() }; assertEquals(1, pytania.get())
            w.sprawdz(naSile = true); w.poczekaj(); assertEquals(2, pytania.get())
        }
        pytania.set(0)
        strona("503 Service Unavailable", "") { u -> val w = Wydanie(4, u); repeat(3) { w.sprawdz(); w.poczekaj() }; assertEquals(3, pytania.get()) }
    }

    @Test fun `numer to same cyfry`() {
        assertEquals(12, numerWersji(" 12 \n")); for (t in listOf("", " ", "-5", "4.1", "4 5", "v5", "99999999999", "٥")) assertNull(t, numerWersji(t))
    }
}
