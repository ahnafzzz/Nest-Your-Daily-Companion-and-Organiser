package com.example.nestyourdailyemotionalcompanion.audio

internal fun resamplePcm16Wav(wav: ByteArray, targetRate: Int): ByteArray {
    if (wav.size <= 44 || targetRate <= 0) return byteArrayOf()
    val sourceRate = (0..3).fold(0) { value, index ->
        value or ((wav[24 + index].toInt() and 0xff) shl (8 * index))
    }
    val source = wav.copyOfRange(44, wav.size)
    if (sourceRate <= 0 || sourceRate == targetRate) return source
    val sourceSamples = source.size / 2
    if (sourceSamples <= 0) return byteArrayOf()
    val targetSamples = (sourceSamples.toLong() * targetRate / sourceRate)
        .coerceAtMost(Int.MAX_VALUE.toLong() / 2)
        .toInt()
    return ByteArray(targetSamples * 2).also { output ->
        repeat(targetSamples) { target ->
            val sourceOffset = (target.toLong() * sourceRate / targetRate)
                .coerceIn(0L, (sourceSamples - 1).toLong())
                .toInt() * 2
            output[target * 2] = source[sourceOffset]
            output[target * 2 + 1] = source[sourceOffset + 1]
        }
    }
}
