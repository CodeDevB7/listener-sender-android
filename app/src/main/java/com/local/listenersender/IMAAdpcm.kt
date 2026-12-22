package com.local.listenersender

/**
 * Stereo IMA ADPCM encoder (4:1 compression).
 * Encodes 4 bytes of stereo 16-bit LE PCM (1 frame) into 1 byte (low nibble L, high nibble R).
 */
class StereoIMAAdpcmEncoder {
    private val indexTable = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val stepTable = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    private var predL = 0
    private var idxL = 0
    private var predR = 0
    private var idxR = 0

    fun reset() {
        predL = 0
        idxL = 0
        predR = 0
        idxR = 0
    }

    private fun encodeSample(sample: Int, isLeft: Boolean): Int {
        var pred = if (isLeft) predL else predR
        var idx = if (isLeft) idxL else idxR
        var step = stepTable[idx]

        var diff = sample - pred
        var nibble = 0
        if (diff < 0) {
            nibble = 8
            diff = -diff
        }

        var delta = step shr 3
        if (diff >= step) {
            nibble = nibble or 4
            diff -= step
            delta += step
        }
        step = step shr 1
        if (diff >= step) {
            nibble = nibble or 2
            diff -= step
            delta += step
        }
        step = step shr 1
        if (diff >= step) {
            nibble = nibble or 1
            delta += step
        }

        pred = if ((nibble and 8) != 0) pred - delta else pred + delta
        if (pred > 32767) pred = 32767 else if (pred < -32768) pred = -32768

        idx += indexTable[nibble and 0x0F]
        if (idx < 0) idx = 0 else if (idx > 88) idx = 88

        if (isLeft) {
            predL = pred
            idxL = idx
        } else {
            predR = pred
            idxR = idx
        }
        return nibble and 0x0F
    }

    fun encode(pcmBytes: ByteArray, length: Int): ByteArray {
        val frames = length / 4
        val out = ByteArray(frames)
        for (i in 0 until frames) {
            val base = i * 4
            val l = (pcmBytes[base].toInt() and 0xFF) or (pcmBytes[base + 1].toInt() shl 8)
            val r = (pcmBytes[base + 2].toInt() and 0xFF) or (pcmBytes[base + 3].toInt() shl 8)
            val nl = encodeSample(l, true)
            val nr = encodeSample(r, false)
            out[i] = ((nr shl 4) or nl).toByte()
        }
        return out
    }
}
