package com.gray.lantern

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

// In-place radix-2 FFT (no Android imports so tests run on the JVM). The size must be a power of two.
fun fft(re: DoubleArray, im: DoubleArray) {
    val n = re.size
    var j = 0
    for (i in 1 until n) {
        var bit = n shr 1
        while ((j and bit) != 0) { j = j xor bit; bit = bit shr 1 }
        j = j xor bit
        if (i < j) {
            val a = re[i]; re[i] = re[j]; re[j] = a
            val b = im[i]; im[i] = im[j]; im[j] = b
        }
    }
    var len = 2
    while (len <= n) {
        val h = len / 2
        for (k in 0 until h) {
            val wr = cos(-2 * PI * k / len); val wi = sin(-2 * PI * k / len)
            var i = k
            while (i < n) {
                val a = i + h
                val tr = re[a] * wr - im[a] * wi; val ti = re[a] * wi + im[a] * wr
                re[a] = re[i] - tr; im[a] = im[i] - ti
                re[i] += tr; im[i] += ti
                i += len
            }
        }
        len *= 2
    }
}
