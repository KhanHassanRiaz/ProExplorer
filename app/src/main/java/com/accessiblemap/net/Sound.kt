package com.accessiblemap.net

import java.text.Normalizer

/**
 * Loose "sounds like" matching for names typed the way they are spoken, mostly Roman Urdu:
 * Gulshan / Gulshen, Masjid / Masjed, Iqbal / Ikbal, Shadman / Shaadmaan, Wapda / Vapda.
 */
object Sound {
    /** Plain lower-case letters and digits, accents removed, words split by single spaces. */
    fun plain(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()

    /** The sound skeleton of one word: consonants only, look-alike sounds merged, no doubles. */
    fun key(word: String): String {
        var s = plain(word).replace(" ", "")
        if (s.isEmpty()) return s
        if (s.any { it !in 'a'..'z' && it !in '0'..'9' }) return s // not Latin script: compare as is
        s = s.replace("sh", "S").replace("ch", "C").replace("ph", "f").replace("gh", "G")
            .replace("kh", "K").replace("q", "k").replace("ck", "k").replace("c", "k")
            .replace("v", "w").replace("x", "ks").replace("h", "")
        if (s.isEmpty()) return "h" // the word was only "h"
        val first = s[0]
        val rest = s.drop(1).filter { it !in "aeiouy" }
        val out = StringBuilder()
        for (ch in (if (first in "aeiouy") "" else first.toString()) + rest) {
            if (out.isEmpty() || out.last() != ch) out.append(ch)
        }
        return out.toString().ifEmpty { first.toString() }
    }

    /** Urdu words and their spellings → the English word OpenStreetMap usually uses. */
    private val SAME: Map<String, String> = mapOf(
        "mosque" to "masjid masjed masjad musjid masjit mosque",
        "fort" to "qila qilla kila killa qala fort",
        "river" to "darya dariya darya river",
        "canal" to "nehar nahar nehr nahr canal",
        "market" to "bazar bazaar bazzar market",
        "station" to "station steshan stashan isteshan istation",
        "hospital" to "hospital haspatal aspatal hasptal",
        "garden" to "bagh baagh garden",
        "temple" to "mandir temple",
        "church" to "girja girjaghar church",
        "shrine" to "mazar mazaar darbar dargah shrine",
        "tomb" to "maqbara makbara maqbarah tomb",
        "chowk" to "chowk chauk chok chouk",
        "school" to "school iskool sakool",
        "airport" to "airport ayrport",
    ).flatMap { (en, all) -> all.split(' ').map { it to en } }.toMap()

    /** One word as compared: the English word if it is a known Urdu word, else its sound skeleton. */
    private fun canon(w: String): String = SAME[w] ?: key(w)

    /** [q] with known Urdu words put in English ("badshahi masjid" → "badshahi mosque"), or null if none. */
    fun english(q: String): String? {
        val w = plain(q).split(' ')
        if (w.none { SAME[it] != null && SAME[it] != it }) return null
        return w.joinToString(" ") { SAME[it] ?: it }
    }

    fun keys(s: String): List<String> = plain(s).split(' ').filter { it.isNotEmpty() }.map { canon(it) }

    /** A simpler spelling to retry with when nothing is found: aa→a, ee→i, oo→u, no double letters. */
    fun simpler(q: String): String {
        var s = plain(q).replace("aa", "a").replace("ee", "i").replace("oo", "u")
            .replace("ph", "f").replace("q", "k")
        s = s.replace(Regex("([a-z])\\1+"), "$1")
        return s
    }

    /**
     * How well [name] matches what was typed: 3 same name, 2 name starts with it (or every typed
     * word starts a word of the name), 1.5 every typed word sounds like a word of the name,
     * 1 contains it, 0 no match.
     */
    fun match(query: String, name: String): Double {
        val q = plain(query); val n = plain(name)
        if (q.isEmpty() || n.isEmpty()) return 0.0
        if (q == n) return 3.0
        if (n.startsWith(q)) return 2.0
        val nw = n.split(' ')
        val qw = q.split(' ')
        if (qw.all { w -> nw.any { it.startsWith(w) } }) return 2.0
        val nk = nw.map { canon(it) }
        // "Gulshan-e-Ravi" = "gulshan ravi": the Urdu joining words (e, ul, ka...) are often not typed
        val glue = setOf("e", "i", "o", "a", "al", "ul", "el", "ud", "ka", "ki", "ke", "de", "di", "da")
        val nCore = nw.filter { it !in glue }.joinToString("") { canon(it) }
        val qCore = q.split(' ').filter { it !in glue }.joinToString("") { canon(it) }
        if (qCore == nCore || keys(q).joinToString("") == nk.joinToString("")) return 2.5
        if (qw.all { w -> val k = canon(w); nk.any { it == k || (k.length >= 3 && it.startsWith(k)) } }) return 1.5
        if (n.contains(q)) return 1.0
        return 0.0
    }
}
