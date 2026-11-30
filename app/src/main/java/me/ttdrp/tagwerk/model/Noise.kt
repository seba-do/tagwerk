package me.ttdrp.tagwerk.model

import kotlin.math.abs
import kotlin.math.exp
import kotlin.random.Random

/** Hintergrundgeräusche für den Focus, alle aus Rauschen berechnet. Keine Aufnahmen, keine Assets. */
enum class FocusSound { BROWN, PINK, RAIN }

/**
 * Ein endloser Strom von Samples im Bereich -1..1. Jede Instanz hat ihren eigenen Filterzustand,
 * also pro Wiedergabe eine neue erzeugen.
 */
abstract class NoiseSource(protected val random: Random) {
    abstract fun next(): Float

    fun fill(buffer: FloatArray) {
        for (i in buffer.indices) buffer[i] = next()
    }

    protected fun white(): Float = random.nextFloat() * 2f - 1f

    companion object {
        fun of(sound: FocusSound, sampleRate: Int, random: Random = Random.Default): NoiseSource = when (sound) {
            FocusSound.BROWN -> Brown(random)
            FocusSound.PINK -> Pink(random)
            FocusSound.RAIN -> Rain(random, sampleRate)
        }
    }
}

/** Integriertes Weißrauschen mit leichtem Abfluss, damit es nicht wegdriftet: tief und weich. */
class Brown(random: Random) : NoiseSource(random) {
    private var last = 0f
    override fun next(): Float {
        last = (last + 0.02f * white()) / 1.02f
        return (last * 3.5f).coerceIn(-1f, 1f)
    }
}

/** Paul Kellets Filter: -3 dB pro Oktave, heller als Brown, dunkler als Weiß. */
class Pink(random: Random) : NoiseSource(random) {
    private var b0 = 0f
    private var b1 = 0f
    private var b2 = 0f
    private var b3 = 0f
    private var b4 = 0f
    private var b5 = 0f
    private var b6 = 0f

    override fun next(): Float {
        val w = white()
        b0 = 0.99886f * b0 + w * 0.0555179f
        b1 = 0.99332f * b1 + w * 0.0750759f
        b2 = 0.96900f * b2 + w * 0.1538520f
        b3 = 0.86650f * b3 + w * 0.3104856f
        b4 = 0.55000f * b4 + w * 0.5329522f
        b5 = -0.7616f * b5 - w * 0.0168980f
        val out = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f
        b6 = w * 0.115926f
        return (out * 0.11f).coerceIn(-1f, 1f)
    }
}

/**
 * Regen: gefiltertes Rauschen als Rauschteppich, dessen Lautstärke langsam schwankt,
 * dazu einzelne Tropfen als kurze, schnell abklingende Rauschstöße.
 */
class Rain(random: Random, private val sampleRate: Int) : NoiseSource(random) {
    private val bed = Pink(random)
    private var low = 0f
    private var swell = 0.7f
    private var swellTarget = 0.7f
    private var drop = 0f
    private val dropDecay = exp(-1f / (0.004f * sampleRate))
    private val dropsPerSample = 18f / sampleRate

    override fun next(): Float {
        // Etwas Höhen weg, sonst klingt es nach Rauschen statt nach Regen.
        low += 0.35f * (bed.next() - low)
        if (random.nextFloat() < 1f / sampleRate) swellTarget = 0.5f + random.nextFloat() * 0.5f
        swell += (swellTarget - swell) * (1f / sampleRate)
        if (random.nextFloat() < dropsPerSample) drop = 0.25f + random.nextFloat() * 0.45f
        val splash = drop * white()
        drop *= dropDecay
        return (low * 1.6f * swell + splash).coerceIn(-1f, 1f)
    }
}

/** Mittlerer Abstand aufeinanderfolgender Samples: grobes Maß für die Helligkeit eines Rauschens. */
fun roughness(samples: FloatArray): Float =
    (1 until samples.size).sumOf { abs(samples[it] - samples[it - 1]).toDouble() }.toFloat() / (samples.size - 1)
