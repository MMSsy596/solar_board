package com.pawboard.keyboard.engine

import com.pawboard.keyboard.layout.KeyRect
import com.pawboard.keyboard.layout.KeyType
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Pure Kotlin offline Glide / Swipe typing decoder.
 * Scores candidate words against a gesture path across QWERTY alpha keys using:
 *  - Start & end key anchor proximity
 *  - Ordered subsequence matching along the sampled key path
 *  - Total Euclidean geometric shape distance
 *  - Frequency boost for user-learned vocabulary + everyday VI/EN words
 */
object GlideDecoder {
    data class Point(val x: Float, val y: Float)

    fun decode(
        points: List<Point>,
        keys: List<KeyRect>,
        candidates: List<Pair<String, Int>>, // (word, freqWeight)
        limit: Int = 5
    ): List<String> {
        if (points.size < 3 || keys.isEmpty() || candidates.isEmpty()) return emptyList()
        val alphaKeys = keys.filter { it.spec.type == KeyType.CHAR && it.spec.output.length == 1 && it.spec.output[0].isLetter() }
        if (alphaKeys.isEmpty()) return emptyList()

        val centers = HashMap<Char, Point>(32)
        var minKeyW = Float.MAX_VALUE
        for (kr in alphaKeys) {
            centers[kr.spec.output[0].lowercaseChar()] = Point(kr.bounds.centerX, kr.bounds.centerY)
            if (kr.bounds.width < minKeyW) minKeyW = kr.bounds.width
        }
        val keyUnit = minKeyW.coerceAtLeast(24f)

        // Build deduplicated ordered path sequence of touched letters
        val seq = StringBuilder(32)
        var prevChar = '\u0000'
        for (pt in points) {
            val nearest = nearestChar(pt.x, pt.y, centers) ?: continue
            if (nearest != prevChar) {
                seq.append(nearest)
                prevChar = nearest
            }
        }
        if (seq.length < 2) return emptyList()

        val startPt = points.first()
        val endPt = points.last()
        val startChar = seq[0]
        val endChar = seq[seq.length - 1]
        val pathStr = seq.toString()

        // Resample gesture path to 18 evenly-spaced points for fast shape comparison
        val resampled = resample(points, 18)

        data class ScoredWord(val word: String, val score: Float)
        val out = ArrayList<ScoredWord>(16)

        for ((word, weight) in candidates) {
            if (word.length < 2) continue
            val folded = TypoCorrector.foldVietnamese(word)
            val firstC = folded.first()
            val lastC = folded.last()
            val firstCenter = centers[firstC] ?: continue
            val lastCenter = centers[lastC] ?: continue

            // Start & end anchor gate (tolerant to ~1.55 keys so fast thumbs still match)
            val dStart = hypot(startPt.x - firstCenter.x, startPt.y - firstCenter.y) / keyUnit
            val dEnd = hypot(endPt.x - lastCenter.x, endPt.y - lastCenter.y) / keyUnit
            if (dStart > 1.75f || dEnd > 1.75f) continue

            // Subsequence coverage along compressed touched-letter path
            val subseqRatio = orderedCoverage(folded, pathStr)
            if (subseqRatio < 0.55f) continue

            // Geometry: mean distance from each word letter center to best forward point along resampled path
            var shapeCost = 0f
            var cursorIdx = 0
            var validLetters = 0
            for (ch in folded) {
                val cPt = centers[ch] ?: continue
                var bestD = Float.MAX_VALUE
                var bestIdx = cursorIdx
                for (i in cursorIdx until resampled.size) {
                    val rp = resampled[i]
                    val dist = hypot(rp.x - cPt.x, rp.y - cPt.y) / keyUnit
                    if (dist < bestD) {
                        bestD = dist
                        bestIdx = i
                    }
                }
                shapeCost += bestD
                cursorIdx = bestIdx
                validLetters++
            }
            if (validLetters == 0) continue
            val avgShapeDist = shapeCost / validLetters
            if (avgShapeDist > 1.45f) continue

            // Combine anchor + shape + coverage + mild length match + frequency boost
            var score = 100f
            score -= dStart * 16f
            score -= dEnd * 16f
            score -= avgShapeDist * 28f
            score += subseqRatio * 24f
            if (firstC == startChar) score += 8f
            if (lastC == endChar) score += 8f
            val lenDiff = abs(folded.length - pathStr.length)
            if (folded.length > pathStr.length + 3) score -= (folded.length - pathStr.length) * 6f
            score -= lenDiff * 0.8f
            // Small boost for higher frequency / user-learned vocabulary (never overwhelms shape!)
            score += (weight.coerceAtMost(40)) * 0.35f

            out.add(ScoredWord(word, score))
        }

        return out
            .sortedByDescending { it.score }
            .distinctBy { it.word }
            .take(limit)
            .map { it.word }
    }

    private fun nearestChar(x: Float, y: Float, centers: Map<Char, Point>): Char? {
        var best: Char? = null
        var bestD = Float.MAX_VALUE
        for ((ch, pt) in centers) {
            val dx = x - pt.x
            val dy = y - pt.y
            val dSq = dx * dx + dy * dy
            if (dSq < bestD) {
                bestD = dSq
                best = ch
            }
        }
        return best
    }

    private fun orderedCoverage(word: String, path: String): Float {
        if (word.isEmpty()) return 0f
        var pIdx = 0
        var hits = 0
        for (ch in word) {
            var found = -1
            for (i in pIdx until path.length) {
                if (path[i] == ch) {
                    found = i
                    break
                }
            }
            if (found >= 0) {
                hits++
                pIdx = found // allow consecutive identical letters ("hello") on same key!
            }
        }
        return hits.toFloat() / word.length.toFloat()
    }

    private fun resample(points: List<Point>, targetCount: Int): List<Point> {
        if (points.size <= 2) return points
        var totalLen = 0f
        val cum = FloatArray(points.size)
        for (i in 1 until points.size) {
            totalLen += hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y)
            cum[i] = totalLen
        }
        if (totalLen < 1f) return listOf(points.first(), points.last())
        val step = totalLen / (targetCount - 1)
        val res = ArrayList<Point>(targetCount)
        res.add(points.first())
        var seg = 1
        for (k in 1 until targetCount - 1) {
            val targetD = k * step
            while (seg < points.size - 1 && cum[seg] < targetD) seg++
            val segStart = cum[seg - 1]
            val segLen = (cum[seg] - segStart).coerceAtLeast(0.001f)
            val t = ((targetD - segStart) / segLen).coerceIn(0f, 1f)
            val p0 = points[seg - 1]
            val p1 = points[seg]
            res.add(Point(p0.x + (p1.x - p0.x) * t, p0.y + (p1.y - p0.y) * t))
        }
        res.add(points.last())
        return res
    }
}
