package com.mustafaadsiz.elektronkatman

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Elektronları temsil eden nesneleri (küp şeker; renkli kapak da olur) bulan ve katmanlara göre sayan
 * saf Kotlin çekirdeği (Android'e bağımlı değildir; bilgisayarda test edilebilir).
 *
 * Girdi: küçültülmüş görüntünün ARGB pikselleri, halkaların merkezi ve halka aralığı (piksel).
 * Halkalar merkezden 1, 2, 3, 4 × aralık uzaklıktadır; çekirdek 0,5 × aralık yarıçaplıdır.
 *
 * Yöntem:
 *  1) Halkaların çevresi bloklara bölünür; her bloğun zemin rengi (ortanca R, G, B) bulunur.
 *     Böylece ışık bir yandan geliyorsa da zemin doğru tahmin edilir.
 *  2) Her pikselin zeminden farkı (kanal başına en büyük fark) hesaplanır. Koyu kartondaki beyaz şeker
 *     ya da beyaz kâğıttaki renkli kapak büyük fark verir; zemin, gölge ve kalem izi küçük.
 *  3) Eşik Otsu yöntemiyle otomatik seçilir (45–140 arasında sınırlanır).
 *  4) Küçük gürültüler (şeker tozu vb.) açma işlemiyle temizlenir, küçük delikler doldurulur.
 *  5) Bitişik pikseller gruplanır. Tek nesnenin alanı, tekil grupların ortanca alanından bulunur;
 *     birbirine değen nesneler alan oranıyla sayılır ve piksellerinin düştüğü katmanlara paylaştırılır.
 *     Merkezdeki sembol / etiket ve kenara taşan geniş bölgeler (masa) sayılmaz.
 */
object CapCore {

    class Blob(val x: Float, val y: Float, val r: Float, val count: Int, val band: Int)

    class Result(
        /** 0 = çekirdek, 1..4 = katmanlar, 5 = halkaların dışı */
        val perBand: IntArray,
        val blobs: List<Blob>,
        val sizeRatio: Float,
        val threshold: Int
    )

    private class Comp {
        var area = 0
        var sumX = 0L
        var sumY = 0L
        var sumXX = 0.0
        var sumYY = 0.0
        var sumXY = 0.0
        var minX = Int.MAX_VALUE
        var maxX = Int.MIN_VALUE
        var minY = Int.MAX_VALUE
        var maxY = Int.MIN_VALUE
        var touchesEdge = false
        var maxDist = 0
        val band = IntArray(6)
        val fill: Float get() = area.toFloat() / ((maxX - minX + 1) * (maxY - minY + 1))
        val aspect: Float
            get() {
                val bw = (maxX - minX + 1).toFloat()
                val bh = (maxY - minY + 1).toFloat()
                return max(bw, bh) / min(bw, bh)
            }

        /** Ana eksenlere göre uzama oranı (yuvarlak kapak ≈ 1, kalem ≫ 1) */
        val elongation: Float
            get() {
                val mx = sumX.toDouble() / area
                val my = sumY.toDouble() / area
                val cxx = sumXX / area - mx * mx
                val cyy = sumYY / area - my * my
                val cxy = sumXY / area - mx * my
                val tr = cxx + cyy
                val det = cxx * cyy - cxy * cxy
                val disc = sqrt(max(0.0, tr * tr / 4 - det))
                val l1 = tr / 2 + disc
                val l2 = max(1e-6, tr / 2 - disc)
                return sqrt(l1 / l2).toFloat()
            }
    }

    const val ROI_FACTOR = 5.6f
    private const val EDGE_FACTOR = 5.4f

    fun analyze(pixels: IntArray, w: Int, h: Int, cx: Float, cy: Float, spacing: Float): Result {
        val empty = Result(IntArray(6), emptyList(), 1f, 0)
        if (w <= 2 || h <= 2 || spacing <= 1f) return empty

        val roiR = spacing * ROI_FACTOR
        val roiR2 = roiR * roiR
        val n = w * h
        val inRoi = BooleanArray(n)
        var total = 0
        for (y in 0 until h) {
            val dy = y + 0.5f - cy
            for (x in 0 until w) {
                val dx = x + 0.5f - cx
                if (dx * dx + dy * dy <= roiR2) {
                    inRoi[y * w + x] = true
                    total++
                }
            }
        }
        if (total == 0) return empty

        // 1) Blok blok zemin rengi (ortanca)
        val bs = max(8, (spacing * 2.5f).roundToInt())
        val nbx = (w + bs - 1) / bs
        val nby = (h + bs - 1) / bs
        val nb = nbx * nby
        val histR = Array(nb) { IntArray(256) }
        val histG = Array(nb) { IntArray(256) }
        val histB = Array(nb) { IntArray(256) }
        val bCount = IntArray(nb)
        val gR = IntArray(256)
        val gG = IntArray(256)
        val gB = IntArray(256)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!inRoi[i]) continue
            val c = pixels[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            val k = (y / bs) * nbx + (x / bs)
            histR[k][r]++; histG[k][g]++; histB[k][b]++
            bCount[k]++
            gR[r]++; gG[g]++; gB[b]++
        }
        val globR = median(gR, total)
        val globG = median(gG, total)
        val globB = median(gB, total)
        val minBlock = bs * bs / 8
        val medR = IntArray(nb) { if (bCount[it] >= minBlock) median(histR[it], bCount[it]) else globR }
        val medG = IntArray(nb) { if (bCount[it] >= minBlock) median(histG[it], bCount[it]) else globG }
        val medB = IntArray(nb) { if (bCount[it] >= minBlock) median(histB[it], bCount[it]) else globB }

        // 2) Zeminden fark
        val diff = IntArray(n)
        val hist = IntArray(256)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!inRoi[i]) continue
            val c = pixels[i]
            val k = (y / bs) * nbx + (x / bs)
            val dr = abs(((c shr 16) and 0xFF) - medR[k])
            val dg = abs(((c shr 8) and 0xFF) - medG[k])
            val db = abs((c and 0xFF) - medB[k])
            val d = max(dr, max(dg, db))
            diff[i] = d
            hist[d]++
        }
        // 3) Otomatik eşik
        val thr = otsu(hist, total).coerceIn(45, 140)

        var mask = BooleanArray(n) { inRoi[it] && diff[it] >= thr }
        mask = dilate(erode(mask, w, h), w, h)
        // Kapak üzerindeki parlama/logo gibi küçük delikleri doldur (büyük boşluklara dokunma)
        val a0Hole = (PI * (0.4 * spacing) * (0.4 * spacing) * 0.6).toInt()
        fillSmallHoles(mask, w, h, a0Hole)
        val dist = distanceTransform(mask, w, h)

        // Bağlı bileşenler (8 komşuluk)
        val visited = BooleanArray(n)
        val stack = IntArray(n)
        val comps = ArrayList<Comp>()
        val edgeR = spacing * EDGE_FACTOR
        for (start in 0 until n) {
            if (!mask[start] || visited[start]) continue
            val comp = Comp()
            var sp = 0
            stack[sp++] = start
            visited[start] = true
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                comp.area++
                if (dist[p] > comp.maxDist) comp.maxDist = dist[p]
                comp.sumX += x
                comp.sumY += y
                comp.sumXX += x.toDouble() * x
                comp.sumYY += y.toDouble() * y
                comp.sumXY += x.toDouble() * y
                if (x < comp.minX) comp.minX = x
                if (x > comp.maxX) comp.maxX = x
                if (y < comp.minY) comp.minY = y
                if (y > comp.maxY) comp.maxY = y
                val dx = x + 0.5f - cx
                val dy = y + 0.5f - cy
                val d = sqrt(dx * dx + dy * dy)
                if (d > edgeR || x == 0 || y == 0 || x == w - 1 || y == h - 1) comp.touchesEdge = true
                val band = min(5, (d / spacing).roundToInt())
                comp.band[band]++
                for (oy in -1..1) {
                    val ny = y + oy
                    if (ny < 0 || ny >= h) continue
                    for (ox in -1..1) {
                        if (ox == 0 && oy == 0) continue
                        val nx = x + ox
                        if (nx < 0 || nx >= w) continue
                        val q = ny * w + nx
                        if (mask[q] && !visited[q]) {
                            visited[q] = true
                            stack[sp++] = q
                        }
                    }
                }
            }
            comps.add(comp)
        }

        // Beklenen tek kapak alanı: çapı halka aralığının ~0,8'i
        val a0 = (PI * (0.4 * spacing) * (0.4 * spacing)).toFloat()
        val candidates = comps.filter { it.area >= 0.10f * a0 }
        val singles = candidates.filter {
            !it.touchesEdge && it.fill >= 0.45f && it.aspect <= 1.6f &&
                it.area >= 0.2f * a0 && it.area <= 6f * a0 && dominantBand(it) in 1..5
        }.map { it.area }.sorted()
        val aRef = if (singles.isNotEmpty()) singles[singles.size / 2].toFloat() else a0
        val capRadius = sqrt(aRef / PI.toFloat())

        val perBand = IntArray(6)
        val blobs = ArrayList<Blob>()
        for (comp in candidates) {
            if (comp.touchesEdge && comp.area > 3f * aRef) continue   // masa / kartonun dışı
            // kalem, ince çizgi vb.: kapaktan ince ve (seyrek ya da uzun) olan gruplar
            if (comp.maxDist < 0.5f * capRadius && (comp.fill < 0.25f || comp.elongation > 4.5f)) continue
            // Çekirdeğin içindeki pikseller (sembol, beyaz etiket) hiç sayılmaz
            val eff = comp.area - comp.band[0]
            val count = min(12, (eff / aRef).roundToInt())
            if (count <= 0) continue
            val bands = comp.band.copyOf().also { it[0] = 0 }
            val alloc = allocate(count, bands, eff)
            var dom = 1
            for (b in 2..5) if (bands[b] > bands[dom]) dom = b
            for (b in 1..5) perBand[b] += alloc[b]
            blobs.add(
                Blob(
                    x = comp.sumX.toFloat() / comp.area + 0.5f,
                    y = comp.sumY.toFloat() / comp.area + 0.5f,
                    r = sqrt(comp.area / PI.toFloat()),
                    count = count,
                    band = dom
                )
            )
        }
        return Result(perBand, blobs, aRef / a0, thr)
    }

    private fun median(hist: IntArray, count: Int): Int {
        val half = (count + 1) / 2
        var acc = 0
        for (v in 0..255) {
            acc += hist[v]
            if (acc >= half) return v
        }
        return 255
    }

    private fun dominantBand(c: Comp): Int {
        var best = 0
        for (b in 1..5) if (c.band[b] > c.band[best]) best = b
        return best
    }

    /** Bir gruptaki kapak sayısını, piksellerinin katmanlara düşen payına göre paylaştırır (en büyük kalan yöntemi). */
    private fun allocate(count: Int, band: IntArray, area: Int): IntArray {
        val quota = DoubleArray(6) { count * band[it].toDouble() / area }
        val alloc = IntArray(6) { floor(quota[it]).toInt() }
        var rem = count - alloc.sum()
        val order = (0 until 6).sortedByDescending { quota[it] - alloc[it] }
        for (b in order) {
            if (rem <= 0) break
            alloc[b]++
            rem--
        }
        return alloc
    }

    fun otsu(hist: IntArray, total: Int): Int {
        var sum = 0.0
        for (i in 0..255) sum += i.toDouble() * hist[i]
        var sumB = 0.0
        var wB = 0
        var best = -1.0
        var thr = 0
        for (t in 0..255) {
            wB += hist[t]
            if (wB == 0) continue
            val wF = total - wB
            if (wF == 0) break
            sumB += t.toDouble() * hist[t]
            val mB = sumB / wB
            val mF = (sum - sumB) / wF
            val v = wB.toDouble() * wF * (mB - mF) * (mB - mF)
            if (v > best) {
                best = v
                thr = t + 1
            }
        }
        return thr
    }

    /** Görüntü kenarına değmeyen ve maxArea'dan küçük arka plan bölgelerini (delikleri) maskeye ekler. */
    private fun fillSmallHoles(m: BooleanArray, w: Int, h: Int, maxArea: Int) {
        val seen = BooleanArray(m.size)
        val stack = IntArray(m.size)
        val region = IntArray(m.size)
        for (start in m.indices) {
            if (m[start] || seen[start]) continue
            var sp = 0
            var count = 0
            var border = false
            stack[sp++] = start
            seen[start] = true
            while (sp > 0) {
                val p = stack[--sp]
                region[count++] = p
                val x = p % w
                val y = p / w
                if (x == 0 || y == 0 || x == w - 1 || y == h - 1) border = true
                if (x > 0 && !m[p - 1] && !seen[p - 1]) { seen[p - 1] = true; stack[sp++] = p - 1 }
                if (x < w - 1 && !m[p + 1] && !seen[p + 1]) { seen[p + 1] = true; stack[sp++] = p + 1 }
                if (y > 0 && !m[p - w] && !seen[p - w]) { seen[p - w] = true; stack[sp++] = p - w }
                if (y < h - 1 && !m[p + w] && !seen[p + w]) { seen[p + w] = true; stack[sp++] = p + w }
            }
            if (!border && count <= maxArea) {
                for (k in 0 until count) m[region[k]] = true
            }
        }
    }

    /** Satranç tahtası uzaklık dönüşümü: her maske pikselinin arka plana uzaklığı. */
    private fun distanceTransform(m: BooleanArray, w: Int, h: Int): IntArray {
        val big = 1 shl 20
        val d = IntArray(m.size) { if (m[it]) big else 0 }
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (d[i] == 0) continue
            var v = d[i]
            v = min(v, 1 + (if (x > 0) d[i - 1] else 0))
            v = min(v, 1 + (if (y > 0) d[i - w] else 0))
            v = min(v, 1 + (if (x > 0 && y > 0) d[i - w - 1] else 0))
            v = min(v, 1 + (if (x < w - 1 && y > 0) d[i - w + 1] else 0))
            d[i] = v
        }
        for (y in h - 1 downTo 0) for (x in w - 1 downTo 0) {
            val i = y * w + x
            if (d[i] == 0) continue
            var v = d[i]
            v = min(v, 1 + (if (x < w - 1) d[i + 1] else 0))
            v = min(v, 1 + (if (y < h - 1) d[i + w] else 0))
            v = min(v, 1 + (if (x < w - 1 && y < h - 1) d[i + w + 1] else 0))
            v = min(v, 1 + (if (x > 0 && y < h - 1) d[i + w - 1] else 0))
            d[i] = v
        }
        return d
    }

    private fun erode(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(m.size)
        for (y in 1 until h - 1) for (x in 1 until w - 1) {
            val i = y * w + x
            if (!m[i]) continue
            var ok = true
            loop@ for (oy in -1..1) for (ox in -1..1) {
                if (!m[i + oy * w + ox]) { ok = false; break@loop }
            }
            out[i] = ok
        }
        return out
    }

    private fun dilate(m: BooleanArray, w: Int, h: Int): BooleanArray {
        val out = BooleanArray(m.size)
        for (y in 0 until h) for (x in 0 until w) {
            val i = y * w + x
            if (!m[i]) continue
            for (oy in -1..1) {
                val ny = y + oy
                if (ny < 0 || ny >= h) continue
                for (ox in -1..1) {
                    val nx = x + ox
                    if (nx < 0 || nx >= w) continue
                    out[ny * w + nx] = true
                }
            }
        }
        return out
    }
}
