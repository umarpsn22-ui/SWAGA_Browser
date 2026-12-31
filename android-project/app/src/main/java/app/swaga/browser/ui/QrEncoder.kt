package app.swaga.browser.ui

/*
 * QR Code encoder (byte mode, versions 1-40, error correction M/Q/H picked automatically).
 * Kotlin port of the QR Code generator library by Project Nayuki, MIT License:
 *
 * Copyright (c) Project Nayuki. (MIT License) https://www.nayuki.io/page/qr-code-generator-library
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated
 * documentation files (the "Software"), to deal in the Software without restriction, including without limitation
 * the rights to use, copy, modify, merge, publish, distribute, sublicense, and/or sell copies of the Software, and to
 * permit persons to whom the Software is furnished to do so, subject to the following conditions: The above
 * copyright notice and this permission notice shall be included in all copies or substantial portions of the
 * Software. THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED.
 */

/** A square QR symbol: [get] is true for a dark module. */
class QrMatrix internal constructor(val size: Int, val version: Int, private val modules: Array<BooleanArray>) {
    operator fun get(x: Int, y: Int): Boolean = x in 0 until size && y in 0 until size && modules[y][x]
}

object QrEncoder {
    private const val MIN_VERSION = 1
    private const val MAX_VERSION = 40

    /** Error correction levels in the order of the capacity tables; the second value is the format-bit code. */
    private enum class Ecc(val formatBits: Int) { LOW(1), MEDIUM(0), QUARTILE(3), HIGH(2) }

    private val ECC_CODEWORDS_PER_BLOCK = arrayOf(
        intArrayOf(-1, 7, 10, 15, 20, 26, 18, 20, 24, 30, 18, 20, 24, 26, 30, 22, 24, 28, 30, 28, 28, 28, 28, 30, 30, 26, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26, 30, 22, 22, 24, 24, 28, 28, 26, 26, 26, 26, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28, 28),
        intArrayOf(-1, 13, 22, 18, 26, 18, 24, 18, 22, 20, 24, 28, 26, 24, 20, 30, 24, 28, 28, 26, 30, 28, 30, 30, 30, 30, 28, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
        intArrayOf(-1, 17, 28, 22, 16, 22, 28, 26, 26, 24, 28, 24, 28, 22, 24, 24, 30, 28, 28, 26, 28, 30, 24, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30, 30),
    )
    private val NUM_ERROR_CORRECTION_BLOCKS = arrayOf(
        intArrayOf(-1, 1, 1, 1, 1, 1, 2, 2, 2, 2, 4, 4, 4, 4, 4, 6, 6, 6, 6, 7, 8, 8, 9, 9, 10, 12, 12, 12, 13, 14, 15, 16, 17, 18, 19, 19, 20, 21, 22, 24, 25),
        intArrayOf(-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5, 5, 8, 9, 9, 10, 10, 11, 13, 14, 16, 17, 17, 18, 20, 21, 23, 25, 26, 28, 29, 31, 33, 35, 37, 38, 40, 43, 45, 47, 49),
        intArrayOf(-1, 1, 1, 2, 2, 4, 4, 6, 6, 8, 8, 8, 10, 12, 16, 12, 17, 16, 18, 21, 20, 23, 23, 25, 27, 29, 34, 34, 35, 38, 40, 43, 45, 48, 51, 53, 56, 59, 62, 65, 68),
        intArrayOf(-1, 1, 1, 2, 4, 4, 4, 5, 6, 8, 8, 11, 11, 16, 16, 18, 16, 19, 21, 25, 25, 25, 34, 30, 32, 35, 37, 40, 42, 45, 48, 51, 54, 57, 60, 63, 66, 70, 74, 77, 81),
    )

    /** Encodes [text] (UTF-8, byte mode). Returns null when it does not fit into the largest symbol. */
    fun encode(text: String): QrMatrix? {
        val data = text.toByteArray(Charsets.UTF_8)
        // Start with a medium error correction (survives dirty or curved screens) and use the smallest symbol.
        var version = MIN_VERSION
        var ecc = Ecc.MEDIUM
        var bitsUsed: Int
        while (true) {
            val capacityBits = numDataCodewords(version, ecc) * 8
            bitsUsed = 4 + charCountBits(version) + data.size * 8
            if (bitsUsed <= capacityBits) break
            if (version >= MAX_VERSION) return null
            version++
        }
        // A free upgrade of the error correction when the data still fits into the same symbol.
        for (candidate in listOf(Ecc.QUARTILE, Ecc.HIGH)) {
            if (bitsUsed <= numDataCodewords(version, candidate) * 8) ecc = candidate
        }
        val bits = ArrayList<Boolean>()
        fun append(value: Int, length: Int) { for (i in length - 1 downTo 0) bits.add(((value ushr i) and 1) != 0) }
        append(0x4, 4)
        append(data.size, charCountBits(version))
        data.forEach { append(it.toInt() and 0xFF, 8) }
        val capacity = numDataCodewords(version, ecc) * 8
        append(0, minOf(4, capacity - bits.size))
        append(0, (8 - bits.size % 8) % 8)
        var pad = 0xEC
        while (bits.size < capacity) { append(pad, 8); pad = pad xor (0xEC xor 0x11) }
        val codewords = ByteArray(bits.size / 8)
        for (i in bits.indices) if (bits[i]) codewords[i ushr 3] = (codewords[i ushr 3].toInt() or (1 shl (7 - (i and 7)))).toByte()
        return Builder(version, ecc, codewords).build()
    }

    private fun charCountBits(version: Int) = if (version <= 9) 8 else 16

    private fun numRawDataModules(ver: Int): Int {
        val size = ver * 4 + 17
        var result = size * size
        result -= 8 * 8 * 3
        result -= 15 * 2 + 1
        result -= (size - 16) * 2
        if (ver >= 2) {
            val numAlign = ver / 7 + 2
            result -= (numAlign - 1) * (numAlign - 1) * 25
            result -= (numAlign - 2) * 2 * 20
            if (ver >= 7) result -= 6 * 3 * 2
        }
        return result
    }

    private fun numDataCodewords(ver: Int, ecc: Ecc) =
        numRawDataModules(ver) / 8 - ECC_CODEWORDS_PER_BLOCK[ecc.ordinal][ver] * NUM_ERROR_CORRECTION_BLOCKS[ecc.ordinal][ver]

    private fun bit(x: Int, i: Int) = ((x ushr i) and 1) != 0

    private fun rsMultiply(x: Int, y: Int): Int {
        var z = 0
        for (i in 7 downTo 0) {
            z = (z shl 1) xor ((z ushr 7) * 0x11D)
            z = z xor (((y ushr i) and 1) * x)
        }
        return z
    }

    private fun rsDivisor(degree: Int): ByteArray {
        val result = ByteArray(degree)
        result[degree - 1] = 1
        var root = 1
        for (i in 0 until degree) {
            for (j in result.indices) {
                result[j] = rsMultiply(result[j].toInt() and 0xFF, root).toByte()
                if (j + 1 < result.size) result[j] = (result[j].toInt() xor result[j + 1].toInt()).toByte()
            }
            root = rsMultiply(root, 0x02)
        }
        return result
    }

    private fun rsRemainder(data: ByteArray, divisor: ByteArray): ByteArray {
        val result = ByteArray(divisor.size)
        for (b in data) {
            val factor = (b.toInt() xor result[0].toInt()) and 0xFF
            System.arraycopy(result, 1, result, 0, result.size - 1)
            result[result.size - 1] = 0
            for (i in result.indices) result[i] = (result[i].toInt() xor rsMultiply(divisor[i].toInt() and 0xFF, factor)).toByte()
        }
        return result
    }

    private class Builder(val version: Int, val ecc: Ecc, val dataCodewords: ByteArray) {
        val size = version * 4 + 17
        val modules = Array(size) { BooleanArray(size) }
        val isFunction = Array(size) { BooleanArray(size) }

        fun build(): QrMatrix {
            drawFunctionPatterns()
            drawCodewords(addEccAndInterleave(dataCodewords))
            var best = 0
            var minPenalty = Int.MAX_VALUE
            for (m in 0 until 8) {
                applyMask(m)
                drawFormatBits(m)
                val penalty = penaltyScore()
                if (penalty < minPenalty) { best = m; minPenalty = penalty }
                applyMask(m)
            }
            applyMask(best)
            drawFormatBits(best)
            return QrMatrix(size, version, modules)
        }

        fun setFunction(x: Int, y: Int, dark: Boolean) { modules[y][x] = dark; isFunction[y][x] = true }

        fun drawFunctionPatterns() {
            for (i in 0 until size) { setFunction(6, i, i % 2 == 0); setFunction(i, 6, i % 2 == 0) }
            drawFinder(3, 3); drawFinder(size - 4, 3); drawFinder(3, size - 4)
            val pos = alignmentPositions()
            for (i in pos.indices) for (j in pos.indices) {
                if (!(i == 0 && j == 0 || i == 0 && j == pos.size - 1 || i == pos.size - 1 && j == 0)) drawAlignment(pos[i], pos[j])
            }
            drawFormatBits(0)
            drawVersion()
        }

        fun drawFormatBits(mask: Int) {
            val data = ecc.formatBits shl 3 or mask
            var rem = data
            for (i in 0 until 10) rem = (rem shl 1) xor ((rem ushr 9) * 0x537)
            val bits = (data shl 10 or rem) xor 0x5412
            for (i in 0..5) setFunction(8, i, bit(bits, i))
            setFunction(8, 7, bit(bits, 6)); setFunction(8, 8, bit(bits, 7)); setFunction(7, 8, bit(bits, 8))
            for (i in 9 until 15) setFunction(14 - i, 8, bit(bits, i))
            for (i in 0 until 8) setFunction(size - 1 - i, 8, bit(bits, i))
            for (i in 8 until 15) setFunction(8, size - 15 + i, bit(bits, i))
            setFunction(8, size - 8, true)
        }

        fun drawVersion() {
            if (version < 7) return
            var rem = version
            for (i in 0 until 12) rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25)
            val bits = version shl 12 or rem
            for (i in 0 until 18) {
                val b = bit(bits, i)
                val a = size - 11 + i % 3
                val c = i / 3
                setFunction(a, c, b); setFunction(c, a, b)
            }
        }

        fun drawFinder(x: Int, y: Int) {
            for (dy in -4..4) for (dx in -4..4) {
                val dist = maxOf(Math.abs(dx), Math.abs(dy))
                val xx = x + dx
                val yy = y + dy
                if (xx in 0 until size && yy in 0 until size) setFunction(xx, yy, dist != 2 && dist != 4)
            }
        }

        fun drawAlignment(x: Int, y: Int) {
            for (dy in -2..2) for (dx in -2..2) setFunction(x + dx, y + dy, maxOf(Math.abs(dx), Math.abs(dy)) != 1)
        }

        fun alignmentPositions(): IntArray {
            if (version == 1) return IntArray(0)
            val numAlign = version / 7 + 2
            val step = (version * 8 + numAlign * 3 + 5) / (numAlign * 4 - 4) * 2
            val result = IntArray(numAlign)
            result[0] = 6
            var pos = size - 7
            for (i in result.size - 1 downTo 1) { result[i] = pos; pos -= step }
            return result
        }

        fun addEccAndInterleave(data: ByteArray): ByteArray {
            val numBlocks = NUM_ERROR_CORRECTION_BLOCKS[ecc.ordinal][version]
            val blockEccLen = ECC_CODEWORDS_PER_BLOCK[ecc.ordinal][version]
            val rawCodewords = numRawDataModules(version) / 8
            val numShortBlocks = numBlocks - rawCodewords % numBlocks
            val shortBlockLen = rawCodewords / numBlocks
            val divisor = rsDivisor(blockEccLen)
            val blocks = ArrayList<ByteArray>()
            var k = 0
            for (i in 0 until numBlocks) {
                val dat = data.copyOfRange(k, k + shortBlockLen - blockEccLen + (if (i < numShortBlocks) 0 else 1))
                k += dat.size
                val block = dat.copyOf(shortBlockLen + 1)
                val e = rsRemainder(dat, divisor)
                System.arraycopy(e, 0, block, block.size - blockEccLen, e.size)
                blocks.add(block)
            }
            val result = ByteArray(rawCodewords)
            var r = 0
            for (i in 0 until blocks[0].size) for (j in blocks.indices) {
                if (i != shortBlockLen - blockEccLen || j >= numShortBlocks) { result[r] = blocks[j][i]; r++ }
            }
            return result
        }

        fun drawCodewords(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0 until 2) {
                    val x = right - j
                    val upward = ((right + 1) and 2) == 0
                    val y = if (upward) size - 1 - vert else vert
                    if (!isFunction[y][x] && i < data.size * 8) {
                        modules[y][x] = bit(data[i ushr 3].toInt(), 7 - (i and 7))
                        i++
                    }
                }
                right -= 2
            }
        }

        fun applyMask(mask: Int) {
            for (y in 0 until size) for (x in 0 until size) {
                val invert = when (mask) {
                    0 -> (x + y) % 2 == 0
                    1 -> y % 2 == 0
                    2 -> x % 3 == 0
                    3 -> (x + y) % 3 == 0
                    4 -> (x / 3 + y / 2) % 2 == 0
                    5 -> x * y % 2 + x * y % 3 == 0
                    6 -> (x * y % 2 + x * y % 3) % 2 == 0
                    else -> ((x + y) % 2 + x * y % 3) % 2 == 0
                }
                modules[y][x] = modules[y][x] xor (invert && !isFunction[y][x])
            }
        }

        fun penaltyScore(): Int {
            var result = 0
            for (y in 0 until size) {
                var runColor = false
                var runX = 0
                val history = IntArray(7)
                for (x in 0 until size) {
                    if (modules[y][x] == runColor) {
                        runX++
                        if (runX == 5) result += 3 else if (runX > 5) result++
                    } else {
                        finderAddHistory(runX, history)
                        if (!runColor) result += finderCount(history) * 40
                        runColor = modules[y][x]
                        runX = 1
                    }
                }
                result += finderTerminate(runColor, runX, history) * 40
            }
            for (x in 0 until size) {
                var runColor = false
                var runY = 0
                val history = IntArray(7)
                for (y in 0 until size) {
                    if (modules[y][x] == runColor) {
                        runY++
                        if (runY == 5) result += 3 else if (runY > 5) result++
                    } else {
                        finderAddHistory(runY, history)
                        if (!runColor) result += finderCount(history) * 40
                        runColor = modules[y][x]
                        runY = 1
                    }
                }
                result += finderTerminate(runColor, runY, history) * 40
            }
            for (y in 0 until size - 1) for (x in 0 until size - 1) {
                val c = modules[y][x]
                if (c == modules[y][x + 1] && c == modules[y + 1][x] && c == modules[y + 1][x + 1]) result += 3
            }
            var dark = 0
            for (row in modules) for (c in row) if (c) dark++
            val total = size * size
            val k = (Math.abs(dark * 20 - total * 10) + total - 1) / total - 1
            return result + k * 10
        }

        fun finderCount(h: IntArray): Int {
            val n = h[1]
            val core = n > 0 && h[2] == n && h[3] == n * 3 && h[4] == n && h[5] == n
            return (if (core && h[0] >= n * 4 && h[6] >= n) 1 else 0) + (if (core && h[6] >= n * 4 && h[0] >= n) 1 else 0)
        }

        fun finderTerminate(color: Boolean, length: Int, h: IntArray): Int {
            var run = length
            if (color) { finderAddHistory(run, h); run = 0 }
            run += size
            finderAddHistory(run, h)
            return finderCount(h)
        }

        fun finderAddHistory(length: Int, h: IntArray) {
            var run = length
            if (h[0] == 0) run += size
            System.arraycopy(h, 0, h, 1, h.size - 1)
            h[0] = run
        }
    }
}
