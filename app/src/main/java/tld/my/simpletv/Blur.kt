package tld.my.simpletv

// The frosted glass's blur, as Simple LG launcher 2.2.10 makes it: three box passes, close to a Gaussian, each box a whole number
// of pixels plus a share of the next, sized to give the blur wanted exactly.

import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

object Blur {
    private val POWER = (ln(0.09) / ln(0.1)).toFloat()

    /** The blur (its standard deviation, px on the 960 x 540 glass) for Frost `strength` (0 to 100): 0.45 px at 10 % (0.9 on
     *  the screen) up to 5 px at 100 % (10 on the screen), about a pixel more on the screen each step. Less than 0.9 px on the
     *  screen did not show on the half-size glass, so 10 % looked like off; up to 14 px, growing as the square, the picture was
     *  blurred away by 60 % and the steps above it only made the glass murkier (seen on the TV). */
    fun sigma(strength: Int): Float {
        val k = strength.coerceIn(0, 100) / 100f
        return if (k <= 0f) 0f else 5f * k.pow(POWER)
    }

    /** How much three passes of a box of half width r (n whole pixels plus a share f of the next) spread a picture: its variance
     *  is (2 (1² + … + n²) + 2 f (n + 1)²) / (2n + 1 + 2f), and three passes give three times that. */
    fun spread(r: Float): Float {
        val n = floor(r).toInt()
        val f = r - n
        var sum = 0f
        for (i in 1..n) sum += 2f * i * i
        return 3 * (sum + 2 * f * (n + 1) * (n + 1)) / (2 * n + 1 + 2 * f)
    }

    /** The half width of the box whose three passes blur by `sigma`, worked out by halving (it has no closed form). Rounding
     *  14 × 0.9 × k² px to whole pixels left 10 % unblurred and spread the others unevenly. */
    fun boxFor(sigma: Float): Float {
        if (sigma <= 0f) return 0f
        var lo = 0f; var hi = sigma + 1; val want = sigma * sigma
        repeat(30) { val mid = (lo + hi) / 2; if (spread(mid) < want) lo = mid else hi = mid }
        return (lo + hi) / 2
    }

    /** Blurs the w x h ARGB pixels by `sigma` in place; the edges repeat the outermost pixels. */
    fun apply(px: IntArray, w: Int, h: Int, sigma: Float) {
        val r = boxFor(sigma)
        if (r <= 0f) return
        repeat(3) { pass(px, w, h, r, true); pass(px, w, h, r, false) }
    }

    /** One box pass along the rows or the columns: the n pixels each side whole, the next ones by the share f. */
    private fun pass(px: IntArray, w: Int, h: Int, radius: Float, rows: Boolean) {
        val n = floor(radius).toInt()
        val f = radius - n
        val span = 2 * n + 1 + 2 * f
        val len = if (rows) w else h
        val lines = if (rows) h else w
        val line = IntArray(len)
        for (l in 0 until lines) {
            for (i in 0 until len) line[i] = if (rows) px[l * w + i] else px[i * w + l]
            fun at(i: Int) = line[min(len - 1, max(0, i))]
            val sum = IntArray(4)
            for (i in -n..n) add(sum, at(i), 1)
            for (i in 0 until len) {
                val a = at(i - n - 1); val b = at(i + n + 1)
                var c = 0
                for (k in 0 until 4) {
                    val shift = 24 - 8 * k
                    val v = (sum[k] + f * (((a shr shift) and 255) + ((b shr shift) and 255))) / span
                    c = c or (min(255, v.roundToInt()) shl shift)
                }
                if (rows) px[l * w + i] = c else px[i * w + l] = c
                add(sum, b, 1); add(sum, at(i - n), -1)
            }
        }
    }

    private fun add(sum: IntArray, c: Int, sign: Int) {
        for (k in 0 until 4) sum[k] += sign * ((c shr (24 - 8 * k)) and 255)
    }
}
