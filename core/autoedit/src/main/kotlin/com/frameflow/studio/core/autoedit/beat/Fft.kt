package com.frameflow.studio.core.autoedit.beat

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** An in-place radix-2 FFT: `re` and `im` hold the signal on entry and its spectrum on return. */
internal object Fft {
    private class Tables(val cos: FloatArray, val sin: FloatArray, val reverse: IntArray)

    private val tables = HashMap<Int, Tables>()

    fun forward(re: FloatArray, im: FloatArray) {
        val n = re.size
        require(n == im.size && n > 0 && n and (n - 1) == 0) { "The FFT needs two arrays of one power-of-two size" }
        val t = tablesFor(n)
        for (i in 0 until n) {
            val j = t.reverse[i]
            if (j > i) {
                val r = re[i]
                re[i] = re[j]
                re[j] = r
                val m = im[i]
                im[i] = im[j]
                im[j] = m
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                for (k in 0 until half) {
                    val c = t.cos[k * step]
                    val s = t.sin[k * step]
                    val i = start + k
                    val j = i + half
                    val tre = re[j] * c + im[j] * s
                    val tim = im[j] * c - re[j] * s
                    re[j] = re[i] - tre
                    im[j] = im[i] - tim
                    re[i] += tre
                    im[i] += tim
                }
                start += size
            }
            size *= 2
        }
    }

    private fun tablesFor(n: Int): Tables = synchronized(tables) {
        tables.getOrPut(n) {
            val bits = Integer.numberOfTrailingZeros(n)
            Tables(
                cos = FloatArray(n / 2) { cos(2 * PI * it / n).toFloat() },
                sin = FloatArray(n / 2) { sin(2 * PI * it / n).toFloat() },
                reverse = IntArray(n) { if (bits == 0) 0 else Integer.reverse(it) ushr (32 - bits) },
            )
        }
    }
}
