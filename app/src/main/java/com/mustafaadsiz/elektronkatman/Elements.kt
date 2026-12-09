package com.mustafaadsiz.elektronkatman

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Uygulamanın tanıdığı elementler ve doğru elektron dizilimleri.
 * shells: 1., 2., 3. ve 4. katmandaki elektron sayıları.
 */
enum class ElementInfo(val symbol: String, val adi: String, val atomNo: Int, val shells: IntArray) {
    NA("Na", "Sodyum", 11, intArrayOf(2, 8, 1, 0)),
    CL("Cl", "Klor", 17, intArrayOf(2, 8, 7, 0)),
    CA("Ca", "Kalsiyum", 20, intArrayOf(2, 8, 8, 2));

    val dizilim: String
        get() = shells.filter { it > 0 }.joinToString(" - ")

    companion object {
        private val firstC = setOf('C', 'c', 'Ç', 'ç', '(')
        private val firstN = setOf('N', 'n')
        private val secondA = setOf('a', 'A', 'α', 'ɑ', 'q', 'à', 'á', 'â', 'ä', 'ã')
        private val secondL = setOf('l', 'L', 'I', 'i', '1', '|', 'ı', 'İ', 'ł', '!', 'Ɩ')

        /**
         * Kamera ile okunan bir sözcüğü elemente çevirir.
         * El yazısında sık görülen okuma hatalarını da kabul eder (Cl → "CI", "C1" vb.).
         * Başına yazılmış atom numarasını ("11Na") yok sayar.
         */
        fun parse(raw: String): ElementInfo? {
            var t = raw.filter { !it.isWhitespace() }
            t = t.trimStart { it.isDigit() }
            t = t.trimEnd { it == '.' || it == ',' || it == ':' || it == ';' }
            if (t.length != 2) return null
            val a = t[0]
            val b = t[1]
            return when {
                a in firstN && b in secondA -> NA
                a in firstC && b in secondA -> CA
                a in firstC && b in secondL -> CL
                else -> null
            }
        }
    }
}

/** Şeker sayımının sonucu (katman başına) */
class CountResult(
    /** index 1..4: katmanlardaki şeker sayısı */
    val perShell: IntArray,
    /** halkaların dışında kalan şekerler */
    val outside: Int,
    /** şeker boyutu / halka aralığına göre beklenen boyut (1 ≈ uygun) */
    val sizeRatio: Float
)

class Feedback(
    val correct: Boolean,
    val accuracy: Int,
    val text: String,
    /** index 1..4: o katman doğru mu */
    val shellOk: BooleanArray,
    val speech: String,
    /** hiç şeker bulunamadıysa true (deneme sayılmaz) */
    val empty: Boolean
)

object FeedbackMaker {
    private val maxPerShell = intArrayOf(2, 8, 8, 2)

    fun evaluate(e: ElementInfo, c: CountResult): Feedback {
        val placed = IntArray(4) { c.perShell[it + 1] }
        val target = e.shells
        val shellOk = BooleanArray(5) { i -> i in 1..4 && placed[i - 1] == target[i - 1] }
        val totalPlaced = placed.sum()

        if (totalPlaced == 0 && c.outside == 0) {
            return Feedback(
                correct = false, accuracy = 0,
                text = "Hiç şeker bulamadım.\n" +
                    "• Şekerleri koyu renk (siyah, lacivert, koyu yeşil) kartonun üzerine koyun; beyaz kâğıtta beyaz şeker görülmez.\n" +
                    "• Ortam aydınlık olsun (gerekirse Fener).\n" +
                    "• Ellerinizi çekip tekrar TAMAM'a basın.",
                shellOk = BooleanArray(5), speech = "Şeker bulamadım.", empty = true
            )
        }

        var err = c.outside
        for (i in 0 until 4) err += abs(placed[i] - target[i])
        val correct = err == 0
        val accuracy = max(0, (100.0 * (1.0 - err.toDouble() / e.atomNo)).roundToInt())

        val sb = StringBuilder()
        if (correct) {
            sb.append("DOĞRU! Tebrikler.\n")
            sb.append("${e.adi} (${e.symbol}): ${e.atomNo} elektron\n")
            sb.append("Katmanlara dağılım: ${e.dizilim}")
        } else {
            sb.append("Henüz doğru değil  •  Doğruluk: %$accuracy\n")
            for (i in 0 until 4) {
                if (placed[i] == 0 && target[i] == 0) continue
                val mark = when {
                    placed[i] == target[i] -> "✓"
                    placed[i] > target[i] -> "✗ fazla"
                    else -> "✗ eksik"
                }
                sb.append("${i + 1}. katman: ${placed[i]} şeker  $mark\n")
            }
            if (totalPlaced != e.atomNo) {
                sb.append("• Toplam $totalPlaced şeker saydım. ${e.adi} atomunun elektron sayısını tekrar düşün.\n")
            }
            if (placed[0] > 2) sb.append("• 1. katman en fazla 2 elektron alır.\n")
            if (placed[1] > 8) sb.append("• 2. katman en fazla 8 elektron alır.\n")
            if (placed[2] > 8) sb.append("• İlk 20 elementte 3. katmana en fazla 8 elektron yerleşir.\n")
            var innerHint = false
            for (i in 1 until 4) {
                if (!innerHint && placed[i] > 0 && placed[i - 1] < maxPerShell[i - 1] && placed[i - 1] < target[i - 1]) {
                    sb.append("• Dış katmana geçmeden önce içteki katman dolmalı.\n")
                    innerHint = true
                }
            }
            if (c.outside > 0) sb.append("• ${c.outside} şeker halkaların dışında kaldı.\n")
        }
        if (c.sizeRatio > 1.9f) {
            sb.append("\nNot: Şekerler halkalara göre büyük görünüyor. Halka boyutunu büyütün ya da telefonu biraz yükseltin.")
        }
        val speech = if (correct) "Doğru! Tebrikler." else "Henüz doğru değil. Tekrar dene."
        return Feedback(correct, if (correct) 100 else accuracy, sb.toString().trimEnd(), shellOk, speech, false)
    }
}
