package com.zirakusa.grabadora.data

import java.text.Normalizer

/**
 * Hides codes, cards and account numbers in the text that leaves the app (Arka, Inicio). In doubt it hides: a price or a
 * date too many is a nuisance, a code too few empties an account.
 *
 * The text is read *folded* (accents, invisible characters and the many Unicode digits undone) and cut on the original.
 * Everything is a single pass over the words, without regular expressions, so a hostile text can't stall it.
 * It works by patterns: see `CHANGELOG.md` for what can still get through.
 */
object Secrets {
    /** How suspicious a text is. [PLAIN] people talking; [HINT] «usa», «transferencia»…; [CODE] «código», «PIN»…; [SERVICE] a service sender. */
    enum class Level { PLAIN, HINT, CODE, SERVICE }

    fun level(text: String): Level = level(tokens(Folded(text)))

    /** [text] with every possible code as «••••••». [floor] raises the suspicion the words of [text] give by themselves. */
    fun mask(text: String, floor: Level = Level.PLAIN): String = scan(text, floor).text

    /**
     * [mask], and whether what was hidden is surely a [code] (the text says «código», or «usa», «ingresa»… right before
     * it) and not just a number that might be one (an account, an order).
     */
    class Scan(val text: String, val code: Boolean)

    fun scan(text: String, floor: Level = Level.PLAIN): Scan {
        if (text.isEmpty()) return Scan(text, false)
        val folded = Folded(text)
        val tokens = tokens(folded)
        val level = maxOf(floor, level(tokens))
        if (level < Level.CODE && tokens.none { it.digits > 0 }) return Scan(text, false)
        val finder = Finder(folded, tokens, level)
        val hidden = finder.find()
        if (hidden.none { it }) return Scan(text, false)
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            if (!hidden[i]) { out.append(text[i++]); continue }
            val from = i
            while (i < text.length && hidden[i]) i++
            out.append("•".repeat(folded.count(from, i).coerceAtLeast(1)))
        }
        return Scan(out.toString(), finder.coded || finder.told)
    }

    // ---- Folding -------------------------------------------------------------------------------------------------

    /** Lower case, without accents or invisible characters, every digit as 0–9. [at] gives the place in the original. */
    private class Folded(val original: String) {
        val text: String
        private val at: IntArray
        private val upper: BooleanArray
        init {
            val out = StringBuilder(original.length)
            var places = IntArray(original.length + 16)
            var caps = BooleanArray(original.length + 16)
            fun add(c: Char, place: Int, cap: Boolean) {
                if (out.length == places.size) { places = places.copyOf(places.size * 2); caps = caps.copyOf(caps.size * 2) }
                places[out.length] = place; caps[out.length] = cap; out.append(c)
            }
            var i = 0
            while (i < original.length) {
                val cp = original.codePointAt(i)
                val place = i
                i += Character.charCount(cp)
                if (cp in 32..126) { add(cp.toChar().lowercaseChar(), place, cp in 65..90); continue }
                if (Character.isWhitespace(cp) || cp == BRAILLE_BLANK) { add(' ', place, false); continue }
                val type = Character.getType(cp).toByte()
                if (type in INVISIBLE || cp in FILLERS) continue
                val value = if (Character.isDigit(cp)) Character.digit(cp, 10) else if (type == Character.OTHER_NUMBER) Character.getNumericValue(cp) else -1
                if (value in 0..9) { add('0' + value, place, false); continue }
                val cap = Character.isUpperCase(cp)
                Normalizer.normalize(String(Character.toChars(cp)), Normalizer.Form.NFKD).lowercase().forEach { c ->
                    if (Character.getType(c.code).toByte() !in INVISIBLE) add(ALIKE[c] ?: c, place, cap)
                }
            }
            text = out.toString(); at = places.copyOf(out.length); upper = caps.copyOf(out.length)
        }
        /** Where the folded character [i] starts in the original (its length at the end). */
        fun start(i: Int) = if (i < at.size) at[i] else original.length
        /** Where the folded character [i] ends in the original, with the accents or invisible characters stuck to it. */
        fun end(i: Int): Int { var n = i + 1; while (n < at.size && at[n] == at[i]) n++; return start(n) }
        fun upper(from: Int, to: Int) = (from until to).all { upper[it] }
        fun anyUpper(from: Int, to: Int) = (from until to).any { upper[it] }
        /** Letters and digits of the original between two of its places (what the «•» stand for). */
        fun count(from: Int, to: Int): Int {
            var i = at.binarySearch(from).let { if (it < 0) -it - 1 else it }
            while (i > 0 && at[i - 1] >= from) i--
            var n = 0
            while (i < at.size && at[i] < to) { if (text[i].isLetterOrDigit()) n++; i++ }
            return n
        }
    }

    private const val BRAILLE_BLANK = 0x2800
    private val INVISIBLE = setOf(Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK, Character.FORMAT,
        Character.CONTROL, Character.SURROGATE, Character.UNASSIGNED)
    /** Letters that show nothing. */
    private val FILLERS = setOf(0x115F, 0x1160, 0x3164, 0xFFA0)
    /** Cyrillic and Greek letters drawn like ours. */
    private val ALIKE = "авекмнорстухіοαρτνικ".toList().zip("abekmhopctyxioaptvik".toList()).toMap()

    // ---- Words ---------------------------------------------------------------------------------------------------

    /** A word, a number or a mix («a4b9c2») of the folded text, from [s] until [e]. */
    private class Token(val s: Int, val e: Int, val word: String, val digits: Int, val letters: Int) {
        var key: Level = Level.PLAIN
        /** Digits of a number written with words («cuatro», «veintinueve»). */
        val spelled = if (digits == 0) NUMBER_WORDS[word] ?: 0 else 0
        val size get() = e - s
        val number get() = digits > 0 && letters == 0
        val currency get() = word in MONEY_BEFORE || word in MONEY_AFTER
    }

    private fun tokens(f: Folded): List<Token> {
        val t = f.text
        val out = ArrayList<Token>()
        fun add(s: Int, e: Int): Token {
            var d = 0
            for (i in s until e) if (t[i] in '0'..'9') d++
            return Token(s, e, if (e - s <= WORD_MAX) t.substring(s, e) else "", d, e - s - d).also { it.key = key(it, t); out += it }
        }
        var i = 0
        while (i < t.length) {
            if (!t[i].isLetterOrDigit()) { i++; continue }
            // A chunk: letters and digits stuck together, seen as its parts (letters | digits).
            val parts = ArrayList<IntRange>()
            while (i < t.length && t[i].isLetterOrDigit()) {
                val from = i
                val digit = t[i] in '0'..'9'
                while (i < t.length && t[i].isLetterOrDigit() && (t[i] in '0'..'9') == digit) i++
                parts += from until i
            }
            val s = parts.first().first
            val e = parts.last().last + 1
            fun digits(p: IntRange) = t[p.first] in '0'..'9'
            if (parts.size == 1) { add(s, e); continue }
            if (parts.size == 2 && digits(parts[0]) && parts[0].count() <= 3 && t.substring(parts[1].first, minOf(e, parts[1].first + WORD_MAX)) in UNITS) {
                add(s, parts[1].first); add(parts[1].first, e); continue                             // 10GB, 24h
            }
            if (e - s <= WORD_MAX && !digits(parts.first()) && !digits(parts.last()) && parts.filter(::digits).sumOf { it.count() } <= minOf(2, e - s - 4) &&
                parts.none { !digits(it) && strong(t.substring(it.first, it.last + 1)) }) {
                val plain = t.substring(s, e).map { LEET[it] ?: it }.joinToString("")
                if (strong(plain)) { add(s, e).key = Level.CODE; continue }                          // c0digo
            }
            // «código482913», «USD100», «您的验证码是482913»: the known word apart, the rest together.
            var from = s
            parts.forEach { p ->
                if (!digits(p) && apart(t, p, edge = p == parts.first() || p == parts.last(), pair = parts.size == 2)) { if (from < p.first) add(from, p.first); add(p.first, p.last + 1); from = p.last + 1 }
            }
            if (from < e) add(from, e)
        }
        // «P.I.N.», «O T P», «c ó d i g o»
        var k = 0
        while (k < out.size) {
            if (out[k].size != 1 || out[k].letters != 1) { k++; continue }
            var n = k
            val word = StringBuilder()
            while (n < out.size && n - k < 10 && out[n].size == 1 && out[n].letters == 1 && (n == k || out[n].s - out[n - 1].e <= 2)) word.append(t[out[n++].s])
            val found = (word.length downTo 3).firstOrNull { word.substring(0, it) in SPACED }
            if (found != null) { for (x in k until k + found) out[x].key = Level.CODE; k += found } else k++
        }
        return out
    }

    /** Known words only count at the [edge] of a chunk: in the middle («4USA82»), or short ones next to a
     * mix («CVC4H9»), they are part of a code. */
    private fun apart(t: String, p: IntRange, edge: Boolean, pair: Boolean): Boolean {
        for (i in p) if (t[i].code >= 0x250) return true                                             // not our alphabet: never part of a code
        if (!edge || p.count() > WORD_MAX || !pair && p.count() < 4) return false
        val w = t.substring(p.first, p.last + 1)
        return strong(w) || (w.length > 2 && hint(w)) || w.length > 2 && w in MONEY_BEFORE || w in MONEY_AFTER
    }

    private fun key(token: Token, t: String): Level = when {
        token.word.isEmpty() -> if (token.letters > 0 && strong(t.substring(token.s, token.e))) Level.CODE else Level.PLAIN
        token.word == "2fa" -> Level.CODE
        token.digits > 0 -> Level.PLAIN                                                               // a mix is never a hint: it may be the code
        strong(token.word) -> Level.CODE
        token.digits == 0 && hint(token.word) -> Level.HINT
        else -> Level.PLAIN
    }
    private fun strong(w: String) = w in CODE_WORDS || CODE_PARTS.any { w.contains(it) } || CODE_ENDS.any { w.endsWith(it) && w.length <= it.length + 4 }
    private fun hint(w: String) = w in HINT_WORDS || HINT_STARTS.any { w.startsWith(it) } || HINT_PARTS.any { w.contains(it) }

    private fun level(tokens: List<Token>): Level = tokens.maxOfOrNull { it.key } ?: Level.PLAIN

    // ---- Finding -------------------------------------------------------------------------------------------------

    private class Finder(val f: Folded, val tokens: List<Token>, val level: Level) {
        val t = f.text
        val hidden = BooleanArray(f.original.length)
        /** Prices, dates and hours: not codes. */
        val kept = BooleanArray(tokens.size)
        val coded = tokens.any { it.key == Level.CODE }
        /** Something hidden came right after «usa», «ingresa»… */
        var told = false
        /** All in capitals: they say nothing about which words are part of a code. */
        val shouting = tokens.none { it.letters > 0 && it.digits == 0 && !f.upper(it.s, it.e) }

        fun find(): BooleanArray {
            for (i in tokens.indices) if (!kept[i] && tokens[i].number) keep(i)
            runs()
            if (level >= Level.CODE) { words(); passwords() }
            return hidden
        }

        fun hide(from: Int, until: Int) { for (i in f.start(from) until f.end(until - 1)) hidden[i] = true }
        fun gap(i: Int) = tokens[i + 1].s - tokens[i].e
        fun digit(i: Int) = i in t.indices && t[i] in '0'..'9'

        /** The number [i] comes right after a code word («código de seguridad: 4829»), or, with [verbs], after «usa», «con»… */
        fun labelled(i: Int, verbs: Boolean = false): Boolean {
            var k = i - 1
            while (k >= 0 && i - k <= 8) {
                val x = tokens[k]
                if (x.key == Level.CODE || (verbs && x.word in LABEL_VERBS)) return true
                if (x.word !in FILL && !x.currency) return false
                k--
            }
            return false
        }
        /** «4829 es tu código», «4829 código». */
        fun announced(i: Int): Boolean {
            var k = i + 1
            if (k < tokens.size && tokens[k].key == Level.CODE && gap(i) <= 3) return true
            if (k >= tokens.size || tokens[k].word !in IS) return false
            while (++k < tokens.size && k - i <= 8) { if (tokens[k].key == Level.CODE) return true; if (tokens[k].word !in FILL) return false }
            return false
        }

        // -- What stays: prices with their currency, whole dates, hours.

        fun keep(i: Int) {
            val end = price(i) ?: moment(i) ?: return
            val digits = (tokens[i].s until end).count { digit(it) }
            if (digits >= 4 && (labelled(i) || announced(last(i, end)))) return
            var k = i
            while (k < tokens.size && tokens[k].s < end) kept[k++] = true
        }
        fun last(i: Int, end: Int): Int { var k = i; while (k + 1 < tokens.size && tokens[k + 1].s < end) k++; return k }
        /** The number at [s] continues another one («48.29», «4-829»). */
        fun continues(s: Int) = s >= 2 && !t[s - 1].isLetter() && t[s - 1] != ' ' && digit(s - 2)
        fun goesOn(e: Int) = digit(e) || (e < t.length && t[e] in TIGHT && digit(e + 1))

        /** Where the price that starts at [i] ends, or null: only with a currency of its own next to it. */
        fun price(i: Int): Int? {
            val s = tokens[i].s
            if (continues(s)) return null
            var e = s
            while (digit(e)) e++
            if (e - s <= 3) {
                val mark = t.getOrNull(e)
                if (mark == '.' || mark == ',' || mark == '\'')
                    while (t.getOrNull(e) == mark && digit(e + 1) && digit(e + 2) && digit(e + 3) && !digit(e + 4)) e += 4
            }
            if ((t.getOrNull(e) == '.' || t.getOrNull(e) == ',') && digit(e + 1)) e += if (digit(e + 2)) 3 else 2
            if (goesOn(e)) return null
            return if (currencyBefore(i) || currencyAfter(i, e)) e else null
        }
        fun space(i: Int) = i in t.indices && t[i] == ' '
        fun currencyBefore(i: Int): Boolean {
            val s = tokens[i].s
            val mine = if (space(s - 1)) 1 else 0
            val p = s - 1 - mine                                                                     // last character of the currency
            if (p < 0) return false
            val from = when {
                Character.getType(t[p]).toByte() == Character.CURRENCY_SYMBOL -> p
                i > 0 && tokens[i - 1].e == p + 1 && tokens[i - 1].word in MONEY_BEFORE -> tokens[i - 1].s
                else -> return false
            }
            // «100$ 4829»: the sign belongs to the number it touches; if it could be of both, of none.
            val other = if (space(from - 1)) 1 else 0
            return !(digit(from - 1 - other) && other <= mine)
        }
        fun currencyAfter(i: Int, e: Int): Boolean {
            if (i > 0 && !kept[i - 1] && tokens[i - 1].digits > 0 && gap(i - 1) <= SEPARATOR) return false // «4 8 2 9 1 3 dólares»
            val mine = if (space(e)) 1 else 0
            val p = e + mine
            if (p >= t.length) return false
            val n = last(i, e) + 1
            val until = when {
                Character.getType(t[p]).toByte() == Character.CURRENCY_SYMBOL -> p + 1
                n < tokens.size && tokens[n].s == p && tokens[n].word in MONEY_AFTER -> return true
                n < tokens.size && tokens[n].s == p && tokens[n].word in MONEY_BEFORE -> tokens[n].e
                else -> return false
            }
            val other = if (space(until)) 1 else 0
            return !(digit(until + other) && other <= mine)
        }

        /** Where a date with its year («21/11/2026») or an hour («15:30») ends, or null. */
        fun moment(i: Int): Int? {
            val a = tokens[i]
            if (continues(a.s)) return null
            val b = tokens.getOrNull(i + 1)?.takeIf { it.number && gap(i) == 1 }
            val c = if (b == null) null else tokens.getOrNull(i + 2)?.takeIf { it.number && gap(i + 1) == 1 }
            if (b != null && c != null && t[a.e] == t[b.e] && t[a.e] in "/-." && !goesOn(c.e)) {
                val x = a.word.toIntOrNull() ?: return null
                val y = b.word.toIntOrNull() ?: return null
                val z = c.word.toIntOrNull() ?: return null
                if (a.size <= 2 && b.size <= 2 && c.size == 4 && z in YEARS && minOf(x, y) in 1..12 && maxOf(x, y) in 1..31) return c.e
                if (a.size == 4 && b.size == 2 && c.size == 2 && x in YEARS && y in 1..12 && z in 1..31) return c.e
            }
            if (b != null && t[a.e] == ':' && a.size <= 2 && b.size == 2 && !goesOn(b.e) && a.word.toInt() <= 23 && b.word.toInt() <= 59) return b.e
            if (a.size != 4 || goesOn(a.e) || i == 0) return null
            val n = a.word.toInt()
            val before = tokens[i - 1].word
            val month = if (before in OF) tokens.getOrNull(i - 2)?.word else before
            if (n in YEARS && month in MONTHS) return a.e                                             // noviembre de 2026
            if (level >= Level.CODE) return null
            if (before in HOUR_BEFORE && n / 100 <= 23 && n % 100 <= 59) return a.e                   // a las 1530
            return if (n in YEARS && before in YEAR_BEFORE) a.e else null
        }

        // -- Numbers and mixes, also split in groups.

        fun item(i: Int) = i < tokens.size && !kept[i] && (tokens[i].digits > 0 && tokens[i].key != Level.CODE || level >= Level.CODE && tokens[i].spelled > 0)
        fun known(x: Token) = x.key != Level.PLAIN || x.currency || x.word in STOP || x.word in MONTHS
        /** Letters that may be a group of a code: one, or up to five in capitals. */
        fun group(i: Int) = i in tokens.indices && tokens[i].let { it.digits == 0 && it.spelled == 0 && it.size <= 5 && (it.size == 1 || !known(it) && f.upper(it.s, it.e)) && it.key != Level.CODE }

        /**
         * Where the text says «código», any short word in capitals next to the number goes with it («48 KTX»). In a text all in
         * capitals only up to three letters, and at its ends no everyday word either ([inside]: numbers on both sides).
         */
        fun loose(i: Int, inside: Boolean, tight: Boolean = false): Boolean {
            if (!coded || i !in tokens.indices || kept[i]) return false
            val x = tokens[i]
            if (x.digits > 0 || x.key == Level.CODE || x.size > (if (shouting) 3 else 5) || !f.upper(x.s, x.e)) return false
            return !shouting || inside || tight || x.word !in FILL && x.word !in SMALL
        }
        /** Only signs, no space, between two words: «48-EL». */
        fun tight(i: Int) = (tokens[i].e until tokens[i + 1].s).none { space(it) }

        /** The item that follows [i] in the same code, or -1. */
        fun next(i: Int): Int {
            val room = if (level == Level.PLAIN) 3 else SEPARATOR
            if (i + 1 >= tokens.size || gap(i) > room) return -1
            if (item(i + 1)) return if (joins(i, i + 1)) i + 1 else -1
            if (level == Level.PLAIN) return -1
            var k = i + 1
            while (k <= i + 4 && (group(k) || loose(k, inside = true)) && (tokens[k].size > 1 || tokens[k].word !in LINKS || tokens[i].size == 1) && k + 1 < tokens.size && gap(k) <= room) k++
            if (k > i + 1 && item(k)) return k
            if (level < Level.CODE) return -1
            k = i + 1
            while (k <= i + 3 && tokens[k].word in JOINERS && k + 1 < tokens.size && gap(k) <= room) k++
            return if (k > i + 1 && item(k)) k else -1
        }
        /** «cuatro ocho 2»: words only go with words and short numbers. */
        fun joins(a: Int, b: Int) = tokens[a].spelled == 0 && tokens[b].spelled == 0 || tokens[a].digits <= 2 && tokens[b].digits <= 2

        fun runs() {
            var i = 0
            while (i < tokens.size) {
                if (!item(i)) { i++; continue }
                var first = i
                var last = i
                while (true) { val n = next(last); if (n < 0) break; last = n }
                val after = last + 1
                if (level > Level.PLAIN) {
                    // «G-482913», «482-ABC», «A 4 B 9»
                    while (first > 0 && !kept[first - 1] && (group(first - 1) && sticks(first - 1, first) ||
                            loose(first - 1, false, tight(first - 1)) && gap(first - 1) <= 3 && t[tokens[first - 1].e] != ':')) first--
                    while (last + 1 < tokens.size && (group(last + 1) && sticks(last, last + 1) || loose(last + 1, false, tight(last)) && gap(last) <= 3)) last++
                }
                if (code(i, first, last)) { hide(tokens[first].s, tokens[last].e); if (labelled(first, verbs = true) || labelled(i, verbs = true)) told = true }
                i = after
            }
        }
        fun sticks(a: Int, b: Int) = (gap(a) == 1 && t[tokens[a].e] in "-_") || (gap(a) <= 3 && tokens[a].size == 1 && tokens[b].size == 1)

        /** Whether the run [first]..[last] (its first number is [item]) may be a code, a card or an account. */
        fun code(item: Int, first: Int, last: Int): Boolean {
            var digits = 0
            var letters = 0
            val number = StringBuilder()
            for (k in first..last) {
                val x = tokens[k]
                if (x.spelled > 0) digits += x.spelled
                else if (x.digits > 0) { digits += x.digits; letters += x.letters; if (number.length < 40) for (c in x.s until x.e) if (digit(c)) number.append(t[c]) }
                else if (x.word !in JOINERS || f.upper(x.s, x.e)) letters += x.letters
            }
            val head = tokens[first]
            if (letters == 0 && digits in 13..19 && luhn(number) && (level > Level.PLAIN || (head.s until tokens[last].e).none { t[it] == '.' })) return true
            if (digits >= 12 && head.word.length >= 4 && head.word[0].isLetter() && head.word[1].isLetter() && digit(head.s + 2) && digit(head.s + 3)) return true // IBAN
            // Six digits is how most codes come, and how people pass them on: «¿te llegó el 482913?».
            if (level == Level.PLAIN && letters == 0 && digits == 6 && (first == last || last == first + 1 && head.size == 3) && !continues(head.s)) return true
            if (level == Level.PLAIN) return alone(first, last, digits, letters)
            val label = labelled(first) || labelled(item) || announced(last)
            if (level != Level.SERVICE && letters == 0 && !label && !labelled(item, verbs = true) && !account(item) && phone(first, digits, number)) return false
            if (digits >= 4 || (label && digits >= 3)) return true
            if (letters == 0 || digits == 0) return false
            return if (level >= Level.CODE) digits + letters >= 4 else digits + letters >= 5 && digits >= 2 || digits + letters >= 4 && labelled(item, verbs = true)
        }
        fun account(i: Int): Boolean {
            var k = i - 1
            while (k >= 0 && i - k <= 6) { if (ACCOUNT.any { tokens[k].word.startsWith(it) }) return true; if (tokens[k].word !in FILL) return false; k-- }
            return false
        }
        fun phone(first: Int, digits: Int, number: CharSequence): Boolean {
            val s = tokens[first].s
            return (t.getOrNull(s - 1) == '+' || t.getOrNull(s - 1) == '(' && t.getOrNull(s - 2) == '+') && digits in 9..13 ||
                number.startsWith("0") && digits in 9..10 || number.startsWith("593") && digits in 11..12
        }
        /** A message that is only the number («482913», «es el 4829»): someone passing on a code. */
        fun alone(first: Int, last: Int, digits: Int, letters: Int): Boolean {
            if (tokens.size - (last - first + 1) > 3) return false
            for (k in tokens.indices) if (k !in first..last && tokens[k].word !in FILL) return false
            return if (letters == 0) digits in 4..8 else first == last && digits >= 2 && digits + letters in 5..10
        }

        fun luhn(n: CharSequence): Boolean {
            var sum = 0
            for (k in n.indices) { var d = n[n.length - 1 - k] - '0'; if (k % 2 == 1) { d *= 2; if (d > 9) d -= 9 }; sum += d }
            return sum % 10 == 0 && n.any { it != '0' }
        }

        // -- Codes made of letters, and passwords.

        /** «Tu código es KXQWZT», «KX-QW-ZT», «KXQWZT es tu clave». */
        fun words() {
            fun caps(i: Int) = i < tokens.size && tokens[i].let { it.digits == 0 && it.key == Level.PLAIN && it.word !in STOP && it.word !in FILL && !it.currency && f.upper(it.s, it.e) }
            var i = 0
            while (i < tokens.size) {
                if (!caps(i)) { i++; continue }
                var last = i
                while (caps(last + 1) && gap(last) <= 3 && (!shouting || tokens[last].size <= 3)) last++
                if ((i..last).sumOf { tokens[it].size } >= 4 && (labelled(i) || announced(last))) hide(tokens[i].s, tokens[last].e)
                i = last + 1
            }
        }

        /** «Contraseña: perrito», «la clave es Perr!to»: up to the next space. */
        fun passwords() {
            tokens.forEachIndexed { i, x ->
                val sure = SECRET_SURE.any { x.word.startsWith(it) }
                if (!sure && x.word !in SECRET_WORDS) return@forEachIndexed
                // «contraseña:», «contraseña es», «la contraseña del wifi es»
                var k = i + 1
                while (k < tokens.size && k <= i + 4 && tokens[k].word !in IS && (tokens[k - 1].e until tokens[k].s).all { space(it) }) k++
                val near = tokens[k - 1].e
                val sign = (near until minOf(near + 3, t.length)).firstOrNull { !space(it) }?.takeIf { t[it] in ":=" }
                var p = if (sign != null) sign + 1 else if (k < tokens.size && k <= i + 5 && tokens[k].word in IS) tokens[k].e else return@forEachIndexed
                while (p < t.length && (space(p) || t[p] in ":=\"'«“*")) p++
                var e = p
                while (e < t.length && e - p < PASSWORD_MAX && !space(e)) e++
                while (e > p && t[e - 1] in ".,;:!?)\"'»”*") e--
                if (e - p < 4) return@forEachIndexed
                val odd = (p until e).any { !t[it].isLetter() } || f.anyUpper(p + 1, e) && !shouting
                if (sign != null || sure || odd) hide(p, e)
            }
        }
    }

    // ---- Lists (folded: lower case, no accents) --------------------------------------------------------------------

    private const val WORD_MAX = 40
    private const val PASSWORD_MAX = 128
    /** Signs and spaces that may split a code («48 - 29 - 13»). */
    private const val SEPARATOR = 8
    private const val TIGHT = ".,'-/:_"
    private val YEARS = 1900..2099
    private fun words(s: String) = s.split(' ').filter { it.isNotEmpty() }.toSet()

    private val LEET = mapOf('0' to 'o', '1' to 'i', '3' to 'e', '4' to 'a', '5' to 's')
    private val CODE_WORDS = words("cod cods cdgo cdg code codes pin pins pines nip nips otp otps pwd pass passwd mfa tfa cvv cvc cvn csc secreto secreta secret " +
        "koд koдa kodu kod 認証 인증")
    private val CODE_PARTS = listOf("codig", "kodig", "contrasen", "password", "passcode", "passphrase", "verific", "verify", "clave", "token", "autentic", "authentic",
        "autentif", "credencial", "credential", "codice", "senha", "验证码", "驗證碼", "校验码", "認証", "인증", "رمز")
    private val CODE_ENDS = listOf("code", "pin", "nip", "otp")
    private val SPACED = words("pin nip otp cvv cvc cod code codigo clave")
    private val HINT_WORDS = words("usa use usar usando using enter entra banca bank banks cta ctas card cards debes nadie anyone segura secure pago pagos payment " +
        "digita digite digitar digitalo escribe escriba teclea teclee pon ponga marca marque responde responda reply uber google telegram facebook instagram " +
        "microsoft amazon paypal apple netflix tiktok deuna pichincha produbanco payphone dinamica dinamico sesion session sign signin vence vto " +
        "uso valido valida validez valid firma saldo iban swift")
    private val HINT_STARTS = listOf("segurid", "securit", "confirm", "autoriz", "authoriz", "aprob", "aprueb", "approv", "transfer", "transac", "transaction", "ingres",
        "introduc", "introduz", "utiliz", "banco", "bancar", "cuenta", "account", "tarjeta", "retir", "withdr", "acced", "acces", "login", "logon", "validar", "validac",
        "expir", "caduc", "compart", "share", "temporal", "consum", "debit", "credit", "deposit", "desbloq", "unlock", "activa", "registr", "identi", "recuper", "recover",
        "reset", "restablec", "whatsapp")
    private val HINT_PARTS = listOf("banco")
    private val LABEL_VERBS = words("usa use usar usando using ingresa ingrese ingresar introduce introduzca introducir digita digite digitar escribe escriba teclea teclee enter " +
        "entra con with pon ponga marca marque utiliza utilice responde responda autoriza autorice confirma confirme aprueba apruebe valida valide")
    private val ACCOUNT = listOf("cuenta", "cta", "tarjeta", "card", "account", "iban", "ahorro", "corriente")
    private val IS = words("es is son are sera como as eh")
    /** Words that may stand between «código» and the code. */
    private val FILL = words("es is son are sera como as eh de del d la el lo los tu tus su sus mi mis your my the for this that este esta ese esa esto eso siguiente following " +
        "un una unico unica temporal seguridad security acceso access login ingreso dinamica dinamico confirmacion confirmation activacion activation autorizacion " +
        "authorization transaccion transferencia retiro sms movil digital web app cliente personal nuevo nueva new num numero nro no number " +
        "aqui ahi va toma ten here time one uso solo ahorros corriente cuenta banco whatsapp google facebook instagram telegram uber")
    /** Words in capitals that aren't a group of a code. */
    private val STOP = words("para por con sin los las una uno que del este esta ese esa for the and you your not don no si se su tu mi es el la en un al lo le de is to of in on at or it " +
        "valido valida valid vale min mins hora horas hrs dia dias am pm sms app web qr url http https www com ec")
    private val SMALL = words("por con sin que si se en a o u y e al le to of in on at or it is don not")
    private val LINKS = words("a e o y u")
    private val JOINERS = words("y e and luego despues then guion dash menos espacio space punto seguido followed by coma mas")
    private val UNITS = words("gb mb kb tb g kg mg m km cm mm ml h hs hr hrs min mins seg sec am pm dias dia ra ro da er to va st nd rd th")
    private val MONEY_BEFORE = words("usd eur cop mxn pen ars clp brl gbp")
    private val MONEY_AFTER = words("dolar dolares dollar dollars euro euros peso pesos sol soles centavo centavos ctvs cents")
    private val MONTHS = words("enero febrero marzo abril mayo junio julio agosto septiembre setiembre octubre noviembre diciembre ene feb mar abr may jun jul ago sep sept set oct " +
        "nov dic january february march april june july august september october november december jan apr aug dec")
    private val OF = words("de del of")
    private val HOUR_BEFORE = words("las at til until")
    private val YEAR_BEFORE = words("de del en ano desde hasta in since year")
    private val SECRET_SURE = listOf("contrasen", "password", "passcode", "passphrase", "senha")
    private val SECRET_WORDS = words("clave claves pwd passwd pass secreto secreta secret")
    private val NUMBER_WORDS: Map<String, Int> =
        words("cero uno dos tres cuatro cinco seis siete ocho nueve zero one two three four five six seven eight nine").associateWith { 1 } +
        words("diez once doce trece catorce quince dieciseis diecisiete dieciocho diecinueve veinte veintiuno veintidos veintitres veinticuatro veinticinco veintiseis " +
            "veintisiete veintiocho veintinueve treinta cuarenta cincuenta sesenta setenta ochenta noventa ten eleven twelve thirteen fourteen fifteen sixteen seventeen " +
            "eighteen nineteen twenty thirty forty fifty sixty seventy eighty ninety").associateWith { 2 }
}
