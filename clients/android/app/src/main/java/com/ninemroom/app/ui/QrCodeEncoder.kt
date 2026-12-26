package com.ninemroom.app.ui

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

/**
 * 纯 Kotlin ISO/IEC 18004 QR Code 编码器（字节模式，纠错等级 L，版本 1–12，最高 367 UTF-8 字节）。
 * 零外部依赖，用于跨端配对二维码展示。
 */
object QrCodeEncoder {
    private data class VersionSpec(
        val version: Int,
        val size: Int,
        val ecPerBlock: Int,
        val g1Blocks: Int,
        val g1Data: Int,
        val g2Blocks: Int,
        val g2Data: Int,
        val alignCenters: IntArray,
    ) {
        val totalDataCodewords: Int get() = g1Blocks * g1Data + g2Blocks * g2Data
    }

    private val specs = listOf(
        VersionSpec(1, 21, 7, 1, 19, 0, 0, intArrayOf()),
        VersionSpec(2, 25, 10, 1, 34, 0, 0, intArrayOf(6, 18)),
        VersionSpec(3, 29, 15, 1, 55, 0, 0, intArrayOf(6, 22)),
        VersionSpec(4, 33, 20, 1, 80, 0, 0, intArrayOf(6, 26)),
        VersionSpec(5, 37, 26, 1, 108, 0, 0, intArrayOf(6, 30)),
        VersionSpec(6, 41, 18, 2, 68, 0, 0, intArrayOf(6, 34)),
        VersionSpec(7, 45, 20, 2, 78, 0, 0, intArrayOf(6, 22, 38)),
        VersionSpec(8, 49, 24, 2, 97, 0, 0, intArrayOf(6, 24, 42)),
        VersionSpec(9, 53, 30, 2, 116, 0, 0, intArrayOf(6, 26, 46)),
        VersionSpec(10, 57, 18, 2, 68, 2, 69, intArrayOf(6, 28, 50)),
        VersionSpec(11, 61, 20, 4, 81, 0, 0, intArrayOf(6, 30, 54)),
        VersionSpec(12, 65, 24, 2, 92, 2, 93, intArrayOf(6, 32, 58)),
    )

    private val gfExp = IntArray(512)
    private val gfLog = IntArray(256)

    init {
        var x = 1
        for (i in 0 until 255) {
            gfExp[i] = x
            gfLog[x] = i
            x = x shl 1
            if ((x and 0x100) != 0) x = x xor 0x11D
        }
        for (i in 255 until 512) {
            gfExp[i] = gfExp[i - 255]
        }
    }

    fun encode(text: String): Array<BooleanArray> {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val v = specs.firstOrNull { spec ->
            val countBits = if (spec.version <= 9) 8 else 16
            4 + countBits + bytes.size * 8 <= spec.totalDataCodewords * 8
        } ?: error("二维码内容过长")

        val dataCodewords = buildDataCodewords(bytes, v)
        val finalCodewords = interleaveBlocks(dataCodewords, v)

        val size = v.size
        val modules = Array(size) { BooleanArray(size) }
        val isFunc = Array(size) { BooleanArray(size) }

        drawFunctionPatterns(modules, isFunc, v)
        drawCodewords(modules, isFunc, finalCodewords, size)

        var bestPenalty = Int.MAX_VALUE
        var bestMatrix: Array<BooleanArray>? = null
        for (mask in 0 until 8) {
            val candidate = Array(size) { r -> modules[r].copyOf() }
            applyMask(candidate, isFunc, size, mask)
            drawFormatBits(candidate, size, mask)
            val penalty = computePenalty(candidate, size)
            if (penalty < bestPenalty) {
                bestPenalty = penalty
                bestMatrix = candidate
            }
        }
        return bestMatrix!!
    }

    fun renderBitmap(text: String, pixelSize: Int = 520, quietZone: Int = 4): Bitmap {
        val matrix = encode(text)
        val dim = matrix.size
        val totalModules = dim + quietZone * 2
        val scale = max(4, pixelSize / totalModules)
        val imgSize = totalModules * scale
        val pixels = IntArray(imgSize * imgSize) { Color.WHITE }
        val darkColor = Color.rgb(18, 18, 22)

        for (r in 0 until dim) {
            for (c in 0 until dim) {
                if (!matrix[r][c]) continue
                val y0 = (r + quietZone) * scale
                val x0 = (c + quietZone) * scale
                for (dy in 0 until scale) {
                    val rowOff = (y0 + dy) * imgSize + x0
                    for (dx in 0 until scale) {
                        pixels[rowOff + dx] = darkColor
                    }
                }
            }
        }
        return Bitmap.createBitmap(pixels, imgSize, imgSize, Bitmap.Config.ARGB_8888)
    }

    private fun buildDataCodewords(data: ByteArray, spec: VersionSpec): ByteArray {
        val bits = ArrayList<Boolean>(spec.totalDataCodewords * 8)
        appendBits(bits, 0b0100, 4)
        appendBits(bits, data.size, if (spec.version <= 9) 8 else 16)
        for (b in data) {
            appendBits(bits, b.toInt() and 0xFF, 8)
        }

        val capBits = spec.totalDataCodewords * 8
        appendBits(bits, 0, minOf(4, capBits - bits.size))
        while (bits.size % 8 != 0) bits.add(false)

        val out = ArrayList<Byte>(spec.totalDataCodewords)
        var idx = 0
        while (idx < bits.size) {
            var v = 0
            for (b in 0 until 8) {
                v = (v shl 1) or (if (bits[idx + b]) 1 else 0)
            }
            out.add(v.toByte())
            idx += 8
        }
        val pads = byteArrayOf(0xEC.toByte(), 0x11)
        var p = 0
        while (out.size < spec.totalDataCodewords) {
            out.add(pads[p++ and 1])
        }
        return out.toByteArray()
    }

    private fun appendBits(bits: MutableList<Boolean>, value: Int, length: Int) {
        for (i in length - 1 downTo 0) {
            bits.add(((value ushr i) and 1) != 0)
        }
    }

    private fun interleaveBlocks(data: ByteArray, spec: VersionSpec): ByteArray {
        val blocks = mutableListOf<Pair<ByteArray, ByteArray>>()
        val gen = buildRsGenerator(spec.ecPerBlock)
        var offset = 0

        repeat(spec.g1Blocks) {
            val slice = data.copyOfRange(offset, offset + spec.g1Data)
            offset += spec.g1Data
            blocks += slice to computeRsEc(slice, gen)
        }
        repeat(spec.g2Blocks) {
            val slice = data.copyOfRange(offset, offset + spec.g2Data)
            offset += spec.g2Data
            blocks += slice to computeRsEc(slice, gen)
        }

        val maxData = max(spec.g1Data, spec.g2Data)
        val res = ArrayList<Byte>(spec.totalDataCodewords + blocks.size * spec.ecPerBlock)
        for (i in 0 until maxData) {
            for ((d, _) in blocks) {
                if (i < d.size) res.add(d[i])
            }
        }
        for (i in 0 until spec.ecPerBlock) {
            for ((_, ec) in blocks) {
                res.add(ec[i])
            }
        }
        return res.toByteArray()
    }

    private fun buildRsGenerator(degree: Int): IntArray {
        var poly = intArrayOf(1)
        for (i in 0 until degree) {
            val next = IntArray(poly.size + 1)
            val root = gfExp[i]
            for (j in poly.indices) {
                next[j] = next[j] xor poly[j]
                next[j + 1] = next[j + 1] xor gfMul(poly[j], root)
            }
            poly = next
        }
        return poly
    }

    private fun computeRsEc(data: ByteArray, gen: IntArray): ByteArray {
        val ecLen = gen.size - 1
        val rem = IntArray(ecLen)
        for (b in data) {
            val factor = (b.toInt() and 0xFF) xor rem[0]
            System.arraycopy(rem, 1, rem, 0, ecLen - 1)
            rem[ecLen - 1] = 0
            for (i in 0 until ecLen) {
                rem[i] = rem[i] xor gfMul(gen[i + 1], factor)
            }
        }
        return ByteArray(ecLen) { rem[it].toByte() }
    }

    private fun gfMul(a: Int, b: Int): Int =
        if (a == 0 || b == 0) 0 else gfExp[gfLog[a] + gfLog[b]]

    private fun drawFunctionPatterns(m: Array<BooleanArray>, f: Array<BooleanArray>, spec: VersionSpec) {
        val size = spec.size
        drawFinder(m, f, 0, 0, size)
        drawFinder(m, f, 0, size - 7, size)
        drawFinder(m, f, size - 7, 0, size)

        for (i in 8 until size - 8) {
            val dark = (i and 1) == 0
            setFunc(m, f, 6, i, dark)
            setFunc(m, f, i, 6, dark)
        }

        val centers = spec.alignCenters
        for (i in centers.indices) {
            for (j in centers.indices) {
                if ((i == 0 && j == 0) ||
                    (i == 0 && j == centers.lastIndex) ||
                    (i == centers.lastIndex && j == 0)
                ) continue
                drawAlignment(m, f, centers[i], centers[j])
            }
        }

        setFunc(m, f, size - 8, 8, true)

        for (i in 0..8) {
            if (i != 6) {
                f[8][i] = true
                f[i][8] = true
            }
        }
        for (i in 0 until 8) {
            f[8][size - 1 - i] = true
            if (i < 7) f[size - 1 - i][8] = true
        }

        if (spec.version >= 7) {
            val verBits = computeVersionBits(spec.version)
            for (i in 0 until 18) {
                val bit = ((verBits ushr i) and 1) != 0
                val a = size - 11 + (i % 3)
                val b = i / 3
                setFunc(m, f, a, b, bit)
                setFunc(m, f, b, a, bit)
            }
        }
    }

    private fun drawFinder(m: Array<BooleanArray>, f: Array<BooleanArray>, row: Int, col: Int, size: Int) {
        for (dr in -1..7) {
            for (dc in -1..7) {
                val r = row + dr
                val c = col + dc
                if (r !in 0 until size || c !in 0 until size) continue
                val inBorder = dr == 0 || dr == 6 || dc == 0 || dc == 6
                val inCenter = dr in 2..4 && dc in 2..4
                val inFinder = dr in 0..6 && dc in 0..6
                setFunc(m, f, r, c, inFinder && (inBorder || inCenter))
            }
        }
    }

    private fun drawAlignment(m: Array<BooleanArray>, f: Array<BooleanArray>, centerR: Int, centerC: Int) {
        for (dr in -2..2) {
            for (dc in -2..2) {
                setFunc(m, f, centerR + dr, centerC + dc, max(abs(dr), abs(dc)) != 1)
            }
        }
    }

    private fun setFunc(m: Array<BooleanArray>, f: Array<BooleanArray>, r: Int, c: Int, dark: Boolean) {
        m[r][c] = dark
        f[r][c] = true
    }

    private fun drawCodewords(m: Array<BooleanArray>, f: Array<BooleanArray>, codewords: ByteArray, size: Int) {
        var bitIdx = 0
        val totalBits = codewords.size * 8
        var upward = true
        var right = size - 1
        while (right >= 1) {
            if (right == 6) right = 5
            for (step in 0 until size) {
                val r = if (upward) size - 1 - step else step
                for (dx in 0..1) {
                    val c = right - dx
                    if (f[r][c]) continue
                    var dark = false
                    if (bitIdx < totalBits) {
                        dark = (((codewords[bitIdx ushr 3].toInt() and 0xFF) ushr (7 - (bitIdx and 7))) and 1) != 0
                        bitIdx++
                    }
                    m[r][c] = dark
                }
            }
            upward = !upward
            right -= 2
        }
    }

    private fun applyMask(m: Array<BooleanArray>, f: Array<BooleanArray>, size: Int, mask: Int) {
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (f[r][c]) continue
                val invert = when (mask) {
                    0 -> ((r + c) and 1) == 0
                    1 -> (r and 1) == 0
                    2 -> c % 3 == 0
                    3 -> (r + c) % 3 == 0
                    4 -> ((r / 2 + c / 3) and 1) == 0
                    5 -> (r * c) % 2 + (r * c) % 3 == 0
                    6 -> (((r * c) % 2 + (r * c) % 3) and 1) == 0
                    7 -> (((r + c) % 2 + (r * c) % 3) and 1) == 0
                    else -> false
                }
                if (invert) m[r][c] = !m[r][c]
            }
        }
    }

    private fun drawFormatBits(m: Array<BooleanArray>, size: Int, mask: Int) {
        val data = (0b01 shl 3) or mask
        var rem = data
        repeat(10) {
            rem = (rem shl 1) xor (((rem ushr 9) and 1) * 0x537)
        }
        val bits = ((data shl 10) or rem) xor 0x5412

        for (i in 0..5) m[8][i] = ((bits ushr (14 - i)) and 1) != 0
        m[8][7] = ((bits ushr 8) and 1) != 0
        m[8][8] = ((bits ushr 7) and 1) != 0
        m[7][8] = ((bits ushr 6) and 1) != 0
        for (i in 0..5) m[5 - i][8] = ((bits ushr (5 - i)) and 1) != 0

        for (i in 0 until 7) m[size - 1 - i][8] = ((bits ushr (14 - i)) and 1) != 0
        for (i in 0 until 8) m[8][size - 8 + i] = ((bits ushr (7 - i)) and 1) != 0
    }

    private fun computeVersionBits(version: Int): Int {
        var rem = version
        repeat(12) {
            rem = (rem shl 1) xor (((rem ushr 11) and 1) * 0x1F25)
        }
        return (version shl 12) or rem
    }

    private fun computePenalty(m: Array<BooleanArray>, size: Int): Int {
        var score = 0
        for (r in 0 until size) {
            var runLen = 1
            for (c in 1 until size) {
                if (m[r][c] == m[r][c - 1]) {
                    runLen++
                    if (runLen == 5) score += 3 else if (runLen > 5) score += 1
                } else runLen = 1
            }
        }
        for (c in 0 until size) {
            var runLen = 1
            for (r in 1 until size) {
                if (m[r][c] == m[r - 1][c]) {
                    runLen++
                    if (runLen == 5) score += 3 else if (runLen > 5) score += 1
                } else runLen = 1
            }
        }
        for (r in 0 until size - 1) {
            for (c in 0 until size - 1) {
                val color = m[r][c]
                if (m[r][c + 1] == color && m[r + 1][c] == color && m[r + 1][c + 1] == color) {
                    score += 3
                }
            }
        }
        var darkCount = 0
        for (r in 0 until size) {
            for (c in 0 until size) {
                if (m[r][c]) darkCount++
            }
        }
        val total = size * size
        score += (abs(darkCount * 20 - total * 10) / total) * 10
        return score
    }
}
