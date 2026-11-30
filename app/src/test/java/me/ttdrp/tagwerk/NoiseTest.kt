package me.ttdrp.tagwerk

import me.ttdrp.tagwerk.model.FocusSound
import me.ttdrp.tagwerk.model.NoiseSource
import me.ttdrp.tagwerk.model.roughness
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt
import kotlin.random.Random

class NoiseTest {
    private val rate = 44_100

    private fun render(sound: FocusSound): FloatArray =
        FloatArray(rate * 2).also { NoiseSource.of(sound, rate, Random(7)).fill(it) }

    private fun rms(s: FloatArray) = sqrt(s.sumOf { (it * it).toDouble() } / s.size).toFloat()

    @Test
    fun `alle Geraeusche bleiben im Bereich und sind hoerbar`() {
        FocusSound.entries.forEach { sound ->
            val samples = render(sound)
            assertTrue("$sound im Bereich", samples.all { it in -1f..1f })
            assertTrue("$sound nicht still: ${rms(samples)}", rms(samples) > 0.03f)
            assertTrue("$sound übersteuert selten", samples.count { abs(it) >= 1f } < samples.size / 100)
        }
    }

    @Test
    fun `Brown ist dunkler als Pink, Pink dunkler als Weiss`() {
        val brown = render(FocusSound.BROWN)
        val pink = render(FocusSound.PINK)
        val white = FloatArray(rate).also { val r = Random(7); for (i in it.indices) it[i] = r.nextFloat() * 2 - 1 }
        // Relativ zur Lautstärke vergleichen, sonst gewinnt einfach das leisere Signal.
        val b = roughness(brown) / rms(brown)
        val p = roughness(pink) / rms(pink)
        val w = roughness(white) / rms(white)
        assertTrue("brown $b < pink $p", b < p)
        assertTrue("pink $p < white $w", p < w)
    }
}
