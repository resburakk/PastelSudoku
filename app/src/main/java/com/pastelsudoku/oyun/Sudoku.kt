package com.pastelsudoku.oyun

import kotlin.random.Random

/** Zorluk seviyeleri. clues: hedef ipucu (açık rakam) sayısı. */
enum class Difficulty(val label: String, val clues: Int, val stars: Int, val singlesOnly: Boolean) {
    EASY("Kolay", 38, 1, true),
    MEDIUM("Orta", 31, 2, true),
    HARD("Zor", 27, 3, false),
    EXPERT("Uzman", 23, 5, false);
}

class Puzzle(val givens: IntArray, val solution: IntArray)

/** Bulmaca üretici ve çözücü. Hücreler 0..80, 0 = boş. */
object Sudoku {
    private const val ALL = 0x3FE // 1..9 bitleri

    fun row(i: Int) = i / 9
    fun col(i: Int) = i % 9
    fun box(i: Int) = (i / 27) * 3 + (i % 9) / 3

    /** Her hücrenin 20 komşusu (aynı satır, sütun ya da kutu). */
    val peers: Array<IntArray> = Array(81) { i ->
        (0 until 81).filter { j ->
            j != i && (row(j) == row(i) || col(j) == col(i) || box(j) == box(i))
        }.toIntArray()
    }

    /** Satır, sütun ve kutu grupları (27 grup x 9 hücre). */
    val units: Array<IntArray> = Array(27) { u ->
        when {
            u < 9 -> IntArray(9) { u * 9 + it }
            u < 18 -> IntArray(9) { it * 9 + (u - 9) }
            else -> {
                val b = u - 18
                val r0 = (b / 3) * 3
                val c0 = (b % 3) * 3
                IntArray(9) { (r0 + it / 3) * 9 + c0 + it % 3 }
            }
        }
    }

    fun candidates(g: IntArray, i: Int): Int {
        var used = 0
        for (p in peers[i]) used = used or (1 shl g[p])
        return ALL and used.inv()
    }

    /** Çözüm sayısını sayar (limit'e ulaşınca durur). */
    fun countSolutions(grid: IntArray, limit: Int = 2): Int {
        val g = grid.copyOf()
        return countRec(g, limit)
    }

    private fun countRec(g: IntArray, limit: Int): Int {
        // En az adaylı boş hücreyi seç
        var best = -1
        var bestMask = 0
        var bestCount = 10
        for (i in 0 until 81) {
            if (g[i] != 0) continue
            val m = candidates(g, i)
            val c = Integer.bitCount(m)
            if (c == 0) return 0
            if (c < bestCount) {
                best = i; bestMask = m; bestCount = c
                if (c == 1) break
            }
        }
        if (best < 0) return 1
        var total = 0
        var m = bestMask
        while (m != 0) {
            val bit = m and -m
            m = m xor bit
            g[best] = Integer.numberOfTrailingZeros(bit)
            total += countRec(g, limit - total)
            if (total >= limit) break
        }
        g[best] = 0
        return total
    }

    /** Rastgele dolu bir çözüm tablosu üretir. */
    fun randomSolution(rnd: Random): IntArray {
        val g = IntArray(81)
        fillRec(g, rnd)
        return g
    }

    private fun fillRec(g: IntArray, rnd: Random): Boolean {
        var best = -1
        var bestMask = 0
        var bestCount = 10
        for (i in 0 until 81) {
            if (g[i] != 0) continue
            val m = candidates(g, i)
            val c = Integer.bitCount(m)
            if (c == 0) return false
            if (c < bestCount) { best = i; bestMask = m; bestCount = c }
        }
        if (best < 0) return true
        val digits = (1..9).filter { bestMask and (1 shl it) != 0 }.shuffled(rnd)
        for (d in digits) {
            g[best] = d
            if (fillRec(g, rnd)) return true
        }
        g[best] = 0
        return false
    }

    /** Yalnızca "tek aday" ve "gizli tek" teknikleriyle çözülebiliyor mu? */
    fun solvableBySingles(grid: IntArray): Boolean {
        val g = grid.copyOf()
        var progress = true
        while (progress) {
            progress = false
            for (i in 0 until 81) {
                if (g[i] != 0) continue
                val m = candidates(g, i)
                if (m == 0) return false
                if (Integer.bitCount(m) == 1) {
                    g[i] = Integer.numberOfTrailingZeros(m)
                    progress = true
                }
            }
            if (progress) continue
            for (u in units) {
                for (d in 1..9) {
                    var place = -1
                    var count = 0
                    var present = false
                    for (i in u) {
                        if (g[i] == d) { present = true; break }
                        if (g[i] == 0 && candidates(g, i) and (1 shl d) != 0) { place = i; count++ }
                    }
                    if (!present && count == 1) {
                        g[place] = d
                        progress = true
                    }
                }
            }
        }
        return g.all { it != 0 }
    }

    private fun makeOnce(d: Difficulty, rnd: Random): Puzzle {
        val solution = randomSolution(rnd)
        val g = solution.copyOf()
        var clues = 81
        // Simetrik çiftler halinde sil (göze hoş gelen dağılım)
        val order = (0..40).shuffled(rnd)
        for (i in order) {
            if (clues <= d.clues) break
            val j = 80 - i
            val a = g[i]
            val b = g[j]
            g[i] = 0
            g[j] = 0
            val removed = if (i == j) 1 else 2
            val ok = clues - removed >= d.clues - 1 &&
                countSolutions(g) == 1 &&
                (!d.singlesOnly || solvableBySingles(g))
            if (ok) clues -= removed else { g[i] = a; g[j] = b }
        }
        // Hedefe ulaşılamadıysa tek tek silmeyi dene
        if (clues > d.clues) {
            for (i in (0 until 81).shuffled(rnd)) {
                if (clues <= d.clues) break
                if (g[i] == 0) continue
                val a = g[i]
                g[i] = 0
                val ok = countSolutions(g) == 1 && (!d.singlesOnly || solvableBySingles(g))
                if (ok) clues-- else g[i] = a
            }
        }
        return Puzzle(g, solution)
    }

    /** Verilen zorlukta tek çözümlü bir bulmaca üretir. */
    fun generate(d: Difficulty, rnd: Random = Random.Default): Puzzle {
        var last: Puzzle? = null
        var bestClues = 99
        val attempts = if (d.singlesOnly) 3 else 40
        for (a in 0 until attempts) {
            val p = makeOnce(d, rnd)
            val clues = p.givens.count { it != 0 }
            val hardEnough = d.singlesOnly || !solvableBySingles(p.givens)
            if (hardEnough && clues <= d.clues + 1) return p
            // En uygun adayı sakla
            val score = clues + if (hardEnough) 0 else 10
            if (score < bestClues) { bestClues = score; last = p }
        }
        return last!!
    }
}
