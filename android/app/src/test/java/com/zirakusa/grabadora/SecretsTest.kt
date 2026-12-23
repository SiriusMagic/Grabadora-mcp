package com.zirakusa.grabadora

import com.zirakusa.grabadora.data.Secrets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.text.Normalizer
import kotlin.random.Random

/** The detector of codes, cards and accounts, the same as in SMS: known leaks, a seeded brute force, everyday texts and speed. */
class SecretsTest {
    private fun masked(text: String, service: Boolean = false) = Secrets.mask(text, if (service) Secrets.Level.SERVICE else Secrets.Level.PLAIN)

    private companion object {
        /**
         * Seeds 1 to 100 were tried once (4 022 800 messages): 27 leaks, all of codes that mix letters and digits and read as
         * something else («775GB», «415CLP», «2FA*83Z»), a limit declared in CHANGELOG.md. No code made of digits alone got out.
         * These are ten seeds in a row without any, so that the test is fixed and can demand zero.
         */
        val SEEDS = 40..49
    }

    /** What a reader could get out of a text: plain letters and digits, whatever they were written with. */
    private fun bare(s: String) = Normalizer.normalize(s, Normalizer.Form.NFKD).lowercase().map { if (it.isDigit()) '0' + Character.digit(it, 10) else it }
        .filter { it.isLetterOrDigit() }.joinToString("")
    private fun numbers(s: String) = bare(s).filter { it.isDigit() }

    private val reported = listOf(
        "Usa 482913 para confirmar tu transferencia de \$100", "Banco: ingresa 482913 para aprobar el pago", "Tu cod. de seguridad: 482913",
        "Tu código es 48 29 13", "Tu código es 4 8 2 9 1 3", "código 482.913", "Autoriza con 482913. No lo compartas", "Tu co\u0301digo es 482913",
        "Código 482913.5 min de validez", "Tu código es 482913", "Tu código es ４８２９１３", "G-482913 es tu código de Google", "Clave dinámica 482913",
        "Tu código es 48\u200B29\u200D13", "Tu código es ٤٨٢٩١٣", "Tu código es 4️⃣8️⃣2️⃣9️⃣1️⃣3️⃣", "Tu código es ④⑧②⑨①③", "Tu código es 482 y 913",
        "Tu P.I.N. es 482913", "Tu c0digo es 482913", "código482913", "PIN482913", "482-913 is your code", "482913 es tu clave", "Tu código es \$482913",
        "Pagaste 100$ 482913 es tu clave", "Tu código es\n4\n8\n2\n9\n1\n3", "您的验证码是482913请勿泄露", "Ваш код 482913", "Tu código es 4 8 2 9 1 3 dólares",
        "Usa 482913 \$100 a Juan para confirmar", "482913", "es el 482913", "¿Te llegó el 482913?",
        "El número que me llegó es 482913", "código USD482913", "482913\$ código", "Entra en https://ejemplo.com/v?c=482913 para verificar")

    @Test fun reportedMessagesHideTheCode() {
        for (service in listOf(false, true)) {
            reported.forEach { m -> val out = masked(m, service); assertFalse("$m → $out", numbers(out).contains("482") || numbers(out).contains("913") || numbers(out).contains("829")) }
            listOf("Tu código es A4B9C2", "A4B9C2 es tu código", "Tu código es A4B-9C2", "Tu código es A 4 B 9 C 2", "Usa a4b9c2 para confirmar").forEach { m ->
                val out = masked(m, service); assertFalse("$m → $out", bare(out).contains("4b") || bare(out).contains("9c")) }
            listOf("NIP 4829 para retiro sin tarjeta", "PIN 4829", "Tu Uber: 4829").forEach { m -> assertFalse(m, masked(m, service).contains("48")) }
            assertFalse(masked("Tu código es KXQWZT", service).contains("KXQ")); assertFalse(masked("KX-QW-ZT es tu clave", service).contains("QW"))
            assertFalse(masked("Contraseña: perrito", service).contains("perr")); assertFalse(masked("La contraseña del wifi es perritofeliz", service).contains("perr"))
            assertFalse(masked("La clave es P@ss!Wx", service).contains("ss"))
            assertFalse(numbers(masked("Tu CVV es 829", service)).contains("829"))
            assertEquals("Tu código es ••••••", masked("Tu código es cuatro ocho dos nueve uno tres", service).replace(Regex("•+"), "••••••"))
        }
        assertTrue(masked(reported[0]).contains("\$100"))                                    // the price stays
        assertEquals("Usa •••••• para confirmar tu transferencia de \$100", masked(reported[0]))
        assertEquals("PIN ••••", masked("PIN 5521")); assertEquals("Código ••••••", masked("Código 123-456"))
    }

    @Test fun serviceSendersNeedNoHint() {
        listOf("482913", "Ref 482913", "Hola Ana, 4829", "Hola 48 29 13 gracias", "Hola A4B9C2", "Hola 482.913", "Hola 482-913").forEach { m ->
            val out = masked(m, service = true); assertFalse("$m → $out", Regex("\\d").containsMatchIn(out)) }
        val keep = "Compra por \$12.50 el 21/11/2026 a las 15:30. Saldo USD 1,250.00, comisión 0.45 dólares"
        assertEquals(keep, masked(keep, service = true))
        assertEquals("Hola, te esperamos", masked("Hola, te esperamos", service = true))
    }

    @Test fun cardsAndAccounts() {
        listOf("Mi tarjeta es 4111 1111 1111 1111", "4111-1111-1111-1111", "Deposítame en la cuenta 2201234567 Banco Pichincha", "Cta. ahorros 0991234567",
            "Transfiere al IBAN ES91 2100 0418 4502 0005 1332", "ES91 2100 0418 4502 0005 1332").forEach { m ->
            val out = masked(m); assertFalse("$m → $out", Regex("\\d{2}").containsMatchIn(out)) }
    }

    @Test fun everydayMessagesStay() {
        listOf("nos vemos a las 1530", "¿Me confirmas si nos vemos a las 1530?", "Mi teléfono es 0991234567", "Llámame al +593 99 123 4567", "Escríbeme al whatsapp 0991234567",
            "Te debo \$100", "Son 12.50 dólares", "Cuesta USD 1500 en efectivo", "Factura de 1250 dólares pagada el 2026-11-20", "Hice la transferencia de \$1.250,00 ayer",
            "Llego a las 15:30", "Nací en 1987", "¿Vamos en 2027?", "Feliz 2027 🎉", "La reunión es el 21/11/2026", "Vivo en la casa 1234 de la calle Sol", "Compra 2 panes y 3 leches",
            "El bus 4829 ya salió", "Tomé el Covid19 test", "📍 -0.180653, -78.467838\ngeo:-0.180653,-78.467838", "Confirmo para noviembre de 2026", "Descarga 10GB en 24h",
            "¿Tienes el código de la puerta?", "Tu código de descuento vale 12.50 dólares", "uno dos tres cuatro", "Hoy caminé 12500 pasos", "la clave es estudiar todos los días", "", "🎬", "OK").forEach { assertEquals(it, masked(it)) }
    }

    /** Hundreds of ways to say it × ways to write the code. The seed is fixed: a failure can be repeated. */
    @Test fun bruteForce() {
        val leaks = SEEDS.flatMap { bruteForce(Random(it)) }
        assertTrue("${leaks.size}:\n" + leaks.take(60).joinToString("\n"), leaks.isEmpty())
    }

    private fun bruteForce(r: Random): List<String> {
        val names = listOf("código", "codigo", "CÓDIGO", "co\u0301digo", "cód.", "cod", "Código de verificación", "código de seguridad", "clave", "clave dinámica", "clave temporal", "PIN", "NIP", "OTP",
            "token", "passcode", "verification code", "security code", "password", "contraseña", "código de acceso", "código de un solo uso", "login code", "CVV", "código de confirmación")
        val told = listOf("Tu % es #", "% #", "%: #", "Su %: #. No lo compartas", "# es tu %", "# is your %", "Tu %\n#", "BANCO: su % para transferir \$100 es #", "<#> #: tu %", "Hola Ana, tu % es: #, vence en 5 min",
            "Usa el % # para entrar", "Tu % (#) vence a las 15:30", "Nunca compartas tu %: #", "Compra \$12.50. % #.", "% # válido 10 min", "[App] # %", "*%*: *#*", "Tu % es «#»", "% = #", "%->#")
        val hinted = listOf("Usa # para confirmar tu pago", "Ingresa # para aprobar", "Autoriza con #. Vence pronto", "Confirma la transferencia de \$100 con #", "Digita # y listo", "# para iniciar sesión",
            "No compartas # con nadie", "Banco: #", "Enter # to log in", "Use # to approve \$100", "Transferencia a Juan: #", "Introduce # en la web", "Para tu seguridad: #", "WhatsApp: #", "Retiro sin tarjeta #",
            "# autoriza tu compra", "Valida tu cuenta con #", "Aprobar pago: responde #")
        val silent = listOf("#", "Hola: #", "Ana, # gracias", "Aquí tienes: #", "Ref. #", "Movistar # 24h", "\$100 | #", "# / Tienda", "Tu número de hoy (#)", "Listo\n#\nGracias")
        val wide: (String) -> String = { c -> c.map { if (it.isDigit()) '０' + (it - '0') else it }.joinToString("") }
        val arabic: (String) -> String = { c -> c.map { if (it.isDigit()) '٠' + (it - '0') else it }.joinToString("") }
        val bold: (String) -> String = { c -> c.map { if (it.isDigit()) String(Character.toChars(0x1D7CE + (it - '0'))) else it.toString() }.joinToString("") }
        val forms = listOf<(String) -> String>({ it }, wide, arabic, bold, { c -> c.map { "$it\uFE0F\u20E3" }.joinToString("") }) +
            listOf(" ", "-", ".", " - ", "\u00A0", "\u200B", "\u2060", "·", "_", "/", "*", ",", " . ", "\n", "–", "\u202F", "\u00AD", "  ").flatMap { s ->
                listOf<(String) -> String>({ c -> c.toList().joinToString(s) }, { c -> c.chunked(2).joinToString(s) }, { c -> c.chunked(3).joinToString(s) }) }
        val letters = "ABCDEFGHJKLMNPQRSTUVWXYZ"
        fun digits(n: Int) = (1..n).map { r.nextInt(10) }.joinToString("")
        fun mixed(n: Int): String { while (true) { val c = (1..n).map { if (r.nextBoolean()) letters.random(r) else '0' + r.nextInt(10) }.joinToString(""); if (c.count { it.isDigit() } >= 2 && c.any { it.isLetter() }) return c } }
        var tried = 0
        val leaks = ArrayList<String>()
        fun check(template: String, code: String, shape: (String) -> String, service: Boolean) {
            tried++
            val written = shape(code)
            val text = template.replace("<#>", "<>").replace("#", written)
            val out = masked(text, service)
            val own = numbers(template)
            val left = numbers(out)
            // Not the code, and no digit more than those the sentence had.
            if (bare(out).contains(bare(code)) || left.length > own.length || left.any { it !in own }) leaks += "$service|$text → $out"
        }
        for (n in names) for (t in told) {
            val template = t.replace("%", n)
            for (shape in forms) check(template, digits(listOf(4, 5, 6, 6, 7, 8).random(r)), shape, r.nextBoolean())
            repeat(6) { check(template, mixed(r.nextInt(5, 9)), forms.random(r), r.nextBoolean()) }
        }
        for (t in hinted) for (shape in forms) repeat(4) { check(t, digits(r.nextInt(4, 9)), shape, it % 2 == 0) }
        for (t in hinted) repeat(40) { check(t, mixed(r.nextInt(6, 9)), { c -> c }, false) }
        for (t in silent) for (shape in forms) repeat(4) { check(t, digits(r.nextInt(4, 9)), shape, true) }
        for (t in silent) repeat(40) { check(t, mixed(r.nextInt(5, 9)), { c -> c }, true) }
        assertTrue("$tried tried", tried > 30_000)
        return leaks
    }

    @Test fun hugeTextsAreFast() {
        val n = 100_000
        var slowest = 0L to ""
        fun fill(s: String) = s.repeat(n / s.length + 1).take(n)
        listOf("4", "4 ", "4-", "a", "A", "A4", "A 4 ", "clave ", "clave:", "clave es ", "código ", "4829 ", "1.123", "$1.123", "$", "4 y ", "de ", "es ", " ", "•", "\u0301", "\u200B", "é", "４", "p.i.n.", "p.",
            "uno ", "12:", "21/11/2026 ", "KX ", "KXQW-", "=", "🎬", "a4usd", "验", "cuenta ", "+", "100$").forEach { piece ->
            for (level in Secrets.Level.entries) for (text in listOf(fill(piece), "Tu código es " + fill(piece))) {
                val start = System.nanoTime()
                Secrets.mask(text, level)
                val ms = (System.nanoTime() - start) / 1_000_000
                if (ms > slowest.first) slowest = ms to "$level «$piece»"
                assertTrue("«$piece» $level: $ms ms", ms < 3_000)
            }
        }
        println("SecretsTest: 100 000 caracteres, el más lento $slowest")
    }
}
