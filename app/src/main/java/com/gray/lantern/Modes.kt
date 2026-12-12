package com.gray.lantern

import kotlin.math.floor
import kotlin.random.Random

// Pure maths for the evening modes (no Android imports so ModesTest can run on the JVM).
fun rgbF(r: Int, g: Int, b: Int) = floatArrayOf(r.toFloat(), g.toFloat(), b.toFloat())

fun mix(a: FloatArray, b: FloatArray, f: Float) = FloatArray(3) { a[it] + (b[it] - a[it]) * f }

fun scale(c: FloatArray, k: Float) = FloatArray(3) { c[it] * k }

// Smoothly walks round the palette; p = 1.0 is exactly the second colour.
fun cyc(pal: List<FloatArray>, p: Float): FloatArray {
    val n = pal.size
    val fl = floor(p)
    val f = p - fl
    return mix(pal[Math.floorMod(fl.toInt(), n)], pal[(Math.floorMod(fl.toInt(), n) + 1) % n], f * f * (3 - 2 * f))
}

// 14 s cycle: in 4 s, hold 4 s, out 6 s.
fun guideLevel(t: Float): Float {
    val p = t % 14f
    return if (p < 4) p / 4 else if (p < 8) 1f else 1 - (p - 8) / 6
}

// Random drift towards (darkened) palette colours; used for flame-like modes.
class Wander(private val pal: List<FloatArray>, private val rate: Float, private val jit: Float) {
    private var cur = pal[0]
    private var tgt = pal[1]
    fun next(): FloatArray {
        if (Random.nextFloat() < rate) tgt = mix(pal[Random.nextInt(pal.size)], rgbF(0, 0, 0), Random.nextFloat() * jit)
        cur = mix(cur, tgt, 0.15f)
        return cur
    }
}

val MODES = listOf("Slow fade", "Breathing", "Candle", "Fireplace", "Ocean", "Aurora", "Lava lamp", "Sunset", "Breathing guide")
val CANDLE = listOf(rgbF(255, 120, 30), rgbF(255, 90, 10), rgbF(255, 150, 50))
val FIRE = listOf(rgbF(255, 60, 0), rgbF(255, 110, 0), rgbF(200, 30, 0), rgbF(255, 150, 20))
val LAVA = listOf(rgbF(255, 40, 0), rgbF(255, 110, 0), rgbF(230, 0, 120), rgbF(255, 0, 60))
val AURORA = listOf(rgbF(20, 200, 120), rgbF(0, 160, 170), rgbF(120, 40, 200), rgbF(40, 220, 160))
val SUNSET = listOf(rgbF(255, 140, 40), rgbF(255, 80, 90), rgbF(150, 40, 160), rgbF(0, 0, 0))
val OCEAN_A = rgbF(0, 40, 120)
val OCEAN_B = rgbF(0, 150, 160)
