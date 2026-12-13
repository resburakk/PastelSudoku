package com.pastelsudoku.oyun

import android.content.SharedPreferences

/** Oyuncu profili: yıldızlar, temalar, ses ayarı ve zorluk başına istatistikler. */
class Profile(private val prefs: SharedPreferences?) {

    var stars = 0
        private set
    val unlocked = linkedSetOf("pastel", "gece")
    var themeId = "pastel"
        private set
    var soundOn = true

    private val solvedCount = IntArray(Difficulty.values().size)
    private val bestMs = LongArray(Difficulty.values().size)

    init {
        load()
    }

    val theme: Theme get() = Themes.byId(themeId)

    fun isUnlocked(t: Theme) = t.cost == 0 || t.id in unlocked

    /** Temayı seçer; kilitliyse ve yıldız yeterliyse açar. Başarıysa true. */
    fun selectTheme(t: Theme): Boolean {
        if (!isUnlocked(t)) {
            if (stars < t.cost) return false
            stars -= t.cost
            unlocked.add(t.id)
        }
        themeId = t.id
        save()
        return true
    }

    fun solved(d: Difficulty) = solvedCount[d.ordinal]
    fun best(d: Difficulty) = bestMs[d.ordinal]

    class Win(val stars: Int, val newBest: Boolean, val noMistakeBonus: Boolean)

    /** Bulmaca çözülünce çağrılır. Hatasız ve ipuçsuz çözüm +1 yıldız bonus. */
    fun onSolved(d: Difficulty, ms: Long, mistakes: Int, hints: Int): Win {
        val k = d.ordinal
        solvedCount[k]++
        val newBest = bestMs[k] == 0L || ms < bestMs[k]
        if (newBest) bestMs[k] = ms
        val perfect = mistakes == 0 && hints == 0
        val earned = d.stars + if (perfect) 1 else 0
        stars += earned
        save()
        return Win(earned, newBest, perfect)
    }

    fun save() {
        val p = prefs ?: return
        p.edit()
            .putInt("pr_stars", stars)
            .putString("pr_unlocked", unlocked.joinToString(","))
            .putString("pr_theme", themeId)
            .putBoolean("pr_sound", soundOn)
            .putString("pr_solved", solvedCount.joinToString(","))
            .putString("pr_best", bestMs.joinToString(","))
            .apply()
    }

    private fun load() {
        val p = prefs ?: return
        stars = p.getInt("pr_stars", 0)
        p.getString("pr_unlocked", null)?.split(",")?.filter { it.isNotBlank() }?.let { unlocked.addAll(it) }
        themeId = Themes.byId(p.getString("pr_theme", "pastel")).id
        if (!isUnlocked(Themes.byId(themeId))) themeId = "pastel"
        soundOn = p.getBoolean("pr_sound", true)
        try {
            p.getString("pr_solved", null)?.split(",")?.forEachIndexed { i, s ->
                if (i < solvedCount.size) solvedCount[i] = s.toInt()
            }
            p.getString("pr_best", null)?.split(",")?.forEachIndexed { i, s ->
                if (i < bestMs.size) bestMs[i] = s.toLong()
            }
        } catch (e: Exception) {
            solvedCount.fill(0)
            bestMs.fill(0L)
        }
    }
}

fun formatTime(ms: Long): String {
    val total = ms / 1000
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}
