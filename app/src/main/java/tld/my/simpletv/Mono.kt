package tld.my.simpletv

// An app's icon turned into its logo's shape alone (Settings → Appearance → Icon style): the background goes, what is left is one
// colour, and all the logos come out about as large. A port of Simple LG launcher's src/gfx/mono.cpp (the idea is Hearth's).

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** A logo cut to its edges: how much each pixel is covered, 0 to 255. */
class Shape(val w: Int, val h: Int, val alpha: ByteArray) {
    /** White, with the shape in the alpha (not premultiplied). */
    fun argb() = IntArray(w * h) { ((alpha[it].toInt() and 255) shl 24) or 0xFFFFFF }
}

object Mono {
    private fun step(a: Float, b: Float, x: Float): Float { val t = ((x - a) / (b - a)).coerceIn(0f, 1f); return t * t * (3 - 2 * t) }

    /** The value that parts a histogram in two best (Otsu), 0-1, and how far the means of the two are. */
    private fun parting(bins: LongArray): Pair<Float, Float> {
        val n = bins.size
        var total = 0.0; var sum = 0.0
        for (i in 0 until n) { total += bins[i]; sum += i.toDouble() * bins[i] }
        var low = 0.0; var lowSum = 0.0; var best = -1.0; var first = 0; var last = 0; var apart = 0f
        for (i in 0 until n - 1) {
            low += bins[i]; lowSum += i.toDouble() * bins[i]
            if (low <= 0 || low >= total) continue
            val d = (sum - lowSum) / (total - low) - lowSum / low; val v = low * (total - low) * d * d
            if (v > best * 1.000001) { best = v; first = i; apart = (d / n).toFloat() }
            if (v >= best * 0.999999) last = i                    // an empty stretch between the two: its middle
        }
        return ((first + last) / 2f + 1) / n to apart
    }

    /** The logo of an icon (`px`: ARGB, not premultiplied); null when there is none to be told (a photo, a picture that fills the
     *  whole icon): the icon is better left as it is. */
    fun logo(px: IntArray, w: Int, h: Int): Shape? {
        val n = w * h
        if (w < 24 || h < 24) return null
        fun a(p: Int) = px[p] ushr 24
        fun c(p: Int, k: Int) = (px[p] shr (16 - 8 * k)) and 255

        // the background: the commonest colour along the edges, when they are not see-through (rounded corners may be)
        val edge = Array(3) { IntArray(256) }
        var ring = 0; var clear = 0
        for (y in 0 until h) for (x in 0 until w) {
            if (x in 3 until w - 3 && y in 3 until h - 3) continue
            val p = y * w + x
            ring++
            if (a(p) < 128) clear++ else for (k in 0..2) edge[k][c(p, k)]++
        }
        val ground = clear * 2 < ring
        val bg = FloatArray(3)
        if (ground) for (k in 0..2) { var left = (ring - clear) / 2; var v = 0; while (left >= edge[k][v]) left -= edge[k][v++]; bg[k] = v.toFloat() }

        // how far each pixel is from it
        val far = FloatArray(n); val light = FloatArray(n); val alpha = FloatArray(n)
        val bins = LongArray(64)
        for (p in 0 until n) {
            var d = a(p) / 255f
            if (ground) {
                val r = c(p, 0) - bg[0]; val g = c(p, 1) - bg[1]; val b = c(p, 2) - bg[2]
                d = if (d < 0.5f) 0f else sqrt((r * r + g * g + b * b) / 3) / 255
            }
            far[p] = d
            light[p] = (0.2126f * c(p, 0) + 0.7152f * c(p, 1) + 0.0722f * c(p, 2)) / 255
            if (d > 0.06f) bins[min(63, (d * 64).toInt())]++
        }
        val all = bins.sum()
        var most = 0f; var seen = 0L
        for (i in 63 downTo 0) { seen += bins[i]; if (all > 0 && seen * 20 >= all) { most = (i + 1) / 64f; break } }      // but for the odd brighter pixel
        if (most < 0.12f) return null

        // The parts that stand out at all, each cut half-way up its own height, so that a logo's paler colour is as good as its
        // brightest. A part whose outer edge is soft is a glow or a shade with the logo in it: it is cut where the two part.
        val part = BooleanArray(n)
        val queue = IntArray(n)
        fun spread(from: Int, inside: (Int) -> Boolean): IntArray {
            var head = 0; var tail = 0
            queue[tail++] = from; part[from] = true
            fun go(q: Int) { if (!part[q] && inside(q)) { part[q] = true; queue[tail++] = q } }
            while (head < tail) {
                val p = queue[head++]; val x = p % w; val y = p / w
                if (x > 0) go(p - 1); if (x < w - 1) go(p + 1); if (y > 0) go(p - w); if (y < h - 1) go(p + w)
            }
            return queue.copyOf(tail)
        }
        val base = max(0.08f, most * 0.2f)
        for (s in 0 until n) {
            if (part[s] || far[s] < base) continue
            val member = spread(s) { far[it] >= base }
            val own = LongArray(64)
            for (p in member) own[min(63, (far[p] * 64).toInt())]++
            var height = FloatArray(member.size) { far[member[it]] }.also { it.sort() }[member.size / 2]
            var rim = 0; var sharp = 0
            for (p in member) {
                val x = p % w; val y = p / w
                var on = false; var up = 0f
                for (d in 0..3) {
                    val dx = if (d == 0) 1 else if (d == 1) -1 else 0; val dy = if (d == 2) 1 else if (d == 3) -1 else 0
                    val ox = x + dx; val oy = y + dy; val ix = x - 2 * dx; val iy = y - 2 * dy
                    if (ox < 0 || oy < 0 || ox >= w || oy >= h || far[oy * w + ox] >= base) continue
                    on = true
                    if (ix in 0 until w && iy in 0 until h) up = max(up, far[iy * w + ix] - far[oy * w + ox])
                }
                if (on) { rim++; if (up > height * 0.45f) sharp++ }
            }
            var level = height * 0.5f
            val soft = sharp * 2 < rim
            if (soft) { val (cut, apart) = parting(own); if (apart > 0.12f) { level = cut; height = max(height, cut * 1.3f) } }
            // a sharp edge keeps the icon's own smoothing: half as far from the background is half covered
            for (p in member) alpha[p] = if (soft) step(level - height * 0.18f, level + height * 0.18f, far[p]) else ((far[p] / height - 0.1f) / 0.8f).coerceIn(0f, 1f)
        }

        // each part of the logo by itself: what in it is much lighter or darker than the rest is a hole (a triangle in a button), but
        // not where it only shades from one to the other; and specks go
        part.fill(false)
        var covered = 0L
        val small = ArrayList<IntArray>()          // parts lower than a fourteenth of the icon: many are a line of small print under a logo
        for (s in 0 until n) {
            if (part[s] || alpha[s] < 0.5f) continue
            val member = spread(s) { alpha[it] >= 0.5f }
            if (member.size.toLong() * 2500 < n) { for (p in member) alpha[p] = 0f; continue }
            val low = member.minOf { it / w }; val high = member.maxOf { it / w }
            if ((high - low + 1) * 14 < h) small.add(member)
            val l = LongArray(64)
            for (p in member) l[min(63, (light[p] * 64).toInt())]++
            val (half, gap) = parting(l)
            val under = member.count { light[it] < half }.toLong(); val between = member.count { abs(light[it] - half) < gap * 0.28f }.toLong()
            val total = member.size.toLong(); val few = min(under, total - under)
            if (gap > 0.28f && few * 40 > total && between * 5 < total) {
                val darkBody = under * 2 > total
                for (p in member) { val k = ((light[p] - half) / (gap * 0.8f) + 0.5f).coerceIn(0f, 1f); alpha[p] *= if (darkBody) 1 - k else k }
                covered += total - few
            } else covered += total
        }
        if (small.size >= 6) for (one in small) for (p in one) alpha[p] = 0f
        // next to nothing, or nearly all of the icon: a picture, not a logo
        if (covered * 100 < n || covered * 100 > n * 72L) return null

        // what is left of a part that went, or of a glow, away from any edge
        val near = BooleanArray(n)
        for (p in 0 until n) {
            if (alpha[p] < 0.5f) continue
            val x = p % w; val y = p / w
            for (j in max(0, y - 1)..min(h - 1, y + 1)) for (i in max(0, x - 1)..min(w - 1, x + 1)) near[j * w + i] = true
        }
        for (p in 0 until n) if (!near[p]) alpha[p] = 0f
        return cut(w, h) { alpha[it] }
    }

    /** The covered part of a w x h picture, a pixel round it kept; null when nothing is. */
    fun cut(w: Int, h: Int, alpha: (Int) -> Float): Shape? {
        var x0 = w; var y0 = h; var x1 = -1; var y1 = -1
        for (p in 0 until w * h) if (alpha(p) > 0.3f) { val x = p % w; val y = p / w; x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y) }
        if (x1 < x0) return null
        x0 = max(0, x0 - 1); y0 = max(0, y0 - 1); x1 = min(w - 1, x1 + 1); y1 = min(h - 1, y1 + 1)
        val ow = x1 - x0 + 1
        return Shape(ow, y1 - y0 + 1, ByteArray(ow * (y1 - y0 + 1)) { (alpha((it / ow + y0) * w + it % ow + x0) * 255).roundToInt().toByte() })
    }

    /** The room a shape of this size takes in a tile of `tw` x `th`: the same area for all, within the tile's margins. */
    fun size(w: Int, h: Int, tw: Float, th: Float): Pair<Float, Float> {
        val k = min(sqrt(0.53f * 0.53f * tw * th / (w.toFloat() * h)), min(tw * 0.76f / w, th * 0.6f / h))
        return w * k to h * k
    }
}
