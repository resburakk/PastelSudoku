package com.pastelsudoku.oyun

import android.content.SharedPreferences

/** Bir hamlenin sonucu (ekran efektleri ve sesler için). */
class MoveResult(
    val placed: Boolean,
    val correct: Boolean,
    val completedUnits: List<Int>,
    val digitFinished: Boolean,
    val solved: Boolean,
    val failed: Boolean
)

/** Oyunun kuralları ve durumu; ekrandan bağımsızdır. */
class SudokuGame {

    companion object {
        const val MAX_MISTAKES = 3
        const val MAX_HINTS = 3
    }

    var difficulty = Difficulty.EASY
        private set
    var givens = IntArray(81)
        private set
    var solution = IntArray(81)
        private set
    /** Oyuncunun ve ipuçlarının yerleştirdiği değerler dahil, tahtadaki rakamlar. */
    val values = IntArray(81)
    /** Not bitleri (1..9). */
    val notes = IntArray(81)
    var mistakes = 0
        private set
    var hintsUsed = 0
        private set
    var elapsedMs = 0L
    var solved = false
        private set
    var failed = false
        private set
    var hasGame = false
        private set
    /** İkinci şans kullanıldı mı (hata hakkı bitince bir kez devam). */
    var secondChanceUsed = false
        private set

    private class Undo(val cell: Int, val value: Int, val notes: IntArray)
    private val undo = ArrayDeque<Undo>()

    val isOver: Boolean get() = solved || failed
    val canUndo: Boolean get() = undo.isNotEmpty() && !isOver
    val hintsLeft: Int get() = MAX_HINTS - hintsUsed

    fun start(p: Puzzle, d: Difficulty) {
        difficulty = d
        givens = p.givens.copyOf()
        solution = p.solution.copyOf()
        restart()
        hasGame = true
    }

    /** Aynı bulmacayı baştan başlatır. */
    fun restart() {
        for (i in 0 until 81) values[i] = givens[i]
        notes.fill(0)
        mistakes = 0
        hintsUsed = 0
        elapsedMs = 0L
        solved = false
        failed = false
        secondChanceUsed = false
        undo.clear()
    }

    fun isGiven(i: Int) = givens[i] != 0
    fun isWrong(i: Int) = values[i] != 0 && values[i] != solution[i]

    /** Bir rakamın tahtada doğru olarak kaç kez yerleştiği. */
    fun countCorrect(d: Int): Int {
        var n = 0
        for (i in 0 until 81) if (values[i] == d && solution[i] == d) n++
        return n
    }

    private fun pushUndo(i: Int) {
        undo.addLast(Undo(i, values[i], notes.copyOf()))
        if (undo.size > 300) undo.removeFirst()
    }

    /** Hücreye rakam koyar. Aynı rakam tekrar basılırsa siler. */
    fun place(i: Int, d: Int): MoveResult? {
        if (isOver || isGiven(i)) return null
        if (values[i] != 0 && values[i] == solution[i]) return null // doğru rakam kilitli
        if (values[i] == d) {
            pushUndo(i)
            values[i] = 0
            return MoveResult(false, true, emptyList(), false, false, false)
        }
        pushUndo(i)
        values[i] = d
        notes[i] = 0
        val correct = d == solution[i]
        if (!correct) {
            mistakes++
            if (mistakes >= MAX_MISTAKES) failed = true
            return MoveResult(true, false, emptyList(), false, false, failed)
        }
        // Komşulardaki bu rakamın notlarını temizle
        val bit = 1 shl d
        for (p in Sudoku.peers[i]) notes[p] = notes[p] and bit.inv()
        return afterCorrect(i, d)
    }

    private fun afterCorrect(i: Int, d: Int): MoveResult {
        val units = intArrayOf(Sudoku.row(i), 9 + Sudoku.col(i), 18 + Sudoku.box(i))
            .filter { u -> Sudoku.units[u].all { values[it] == solution[it] } }
        val digitDone = countCorrect(d) == 9
        solved = (0 until 81).all { values[it] == solution[it] }
        if (solved) undo.clear()
        return MoveResult(true, true, units, digitDone, solved, false)
    }

    fun toggleNote(i: Int, d: Int): Boolean {
        if (isOver || values[i] != 0) return false
        pushUndo(i)
        notes[i] = notes[i] xor (1 shl d)
        return true
    }

    fun erase(i: Int): Boolean {
        if (isOver || isGiven(i)) return false
        if (values[i] != 0 && values[i] == solution[i]) return false
        if (values[i] == 0 && notes[i] == 0) return false
        pushUndo(i)
        values[i] = 0
        notes[i] = 0
        return true
    }

    /** Geri alınan hücreyi döndürür. */
    fun undoLast(): Int {
        if (!canUndo) return -1
        val u = undo.removeLast()
        values[u.cell] = u.value
        for (k in 0 until 81) notes[k] = u.notes[k]
        return u.cell
    }

    /** İpucu: seçili hücreyi (uygunsa) ya da rastgele bir boş hücreyi doğru rakamla doldurur. */
    fun hint(selected: Int): Pair<Int, MoveResult>? {
        if (isOver || hintsLeft <= 0) return null
        val target = if (selected in 0..80 && values[selected] != solution[selected]) selected
        else (0 until 81).filter { values[it] != solution[it] }.randomOrNull() ?: return null
        hintsUsed++
        pushUndo(target)
        val d = solution[target]
        values[target] = d
        notes[target] = 0
        val bit = 1 shl d
        for (p in Sudoku.peers[target]) notes[p] = notes[p] and bit.inv()
        return Pair(target, afterCorrect(target, d))
    }

    /** Hata hakkı bitince bir kez devam etme. */
    fun useSecondChance(): Boolean {
        if (!failed || secondChanceUsed) return false
        secondChanceUsed = true
        failed = false
        mistakes = MAX_MISTAKES - 1
        // Yanlış rakamları temizle
        for (i in 0 until 81) if (isWrong(i)) values[i] = 0
        undo.clear()
        return true
    }

    // ---------------- Kayıt ----------------

    fun save(p: SharedPreferences) {
        p.edit()
            .putBoolean("g_has", hasGame)
            .putString("g_diff", difficulty.name)
            .putString("g_givens", givens.joinToString(""))
            .putString("g_solution", solution.joinToString(""))
            .putString("g_values", values.joinToString(""))
            .putString("g_notes", notes.joinToString(","))
            .putInt("g_mistakes", mistakes)
            .putInt("g_hints", hintsUsed)
            .putString("g_elapsed", elapsedMs.toString())
            .putBoolean("g_solved", solved)
            .putBoolean("g_failed", failed)
            .putBoolean("g_second", secondChanceUsed)
            .apply()
    }

    fun load(p: SharedPreferences): Boolean {
        if (!p.getBoolean("g_has", false)) return false
        return try {
            val gv = p.getString("g_givens", "")!!
            val sol = p.getString("g_solution", "")!!
            val vals = p.getString("g_values", "")!!
            val nts = p.getString("g_notes", "")!!.split(",")
            if (gv.length != 81 || sol.length != 81 || vals.length != 81 || nts.size != 81) return false
            difficulty = Difficulty.valueOf(p.getString("g_diff", "EASY")!!)
            givens = IntArray(81) { gv[it] - '0' }
            solution = IntArray(81) { sol[it] - '0' }
            for (i in 0 until 81) {
                values[i] = vals[i] - '0'
                notes[i] = nts[i].toInt()
            }
            mistakes = p.getInt("g_mistakes", 0)
            hintsUsed = p.getInt("g_hints", 0)
            elapsedMs = p.getString("g_elapsed", "0")!!.toLong()
            solved = p.getBoolean("g_solved", false)
            failed = p.getBoolean("g_failed", false)
            secondChanceUsed = p.getBoolean("g_second", false)
            undo.clear()
            hasGame = true
            true
        } catch (e: Exception) {
            false
        }
    }
}
