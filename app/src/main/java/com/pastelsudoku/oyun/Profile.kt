package com.pastelsudoku.oyun

import android.content.SharedPreferences
import java.time.LocalDate

/** Bir zorluk seviyesinin (ya da tümünün) istatistikleri. */
class DiffStats {
    /** Başlanan oyun */
    var started = 0
    /** Kazanılan oyun (eski sürümden aktarılanlar dahil) */
    var won = 0
    /** Kazanma oranı için: istatistik kaydı başladıktan sonraki başlanan / kazanılan */
    var rateStarted = 0
    var rateWon = 0
    var perfect = 0
    var noHint = 0
    var bestMs = 0L
    var totalWinMs = 0L
    var timedWins = 0
    var playMs = 0L
    var streak = 0
    var bestStreak = 0

    val winRate: Int get() = if (rateStarted == 0) -1 else (rateWon * 100 + rateStarted / 2) / rateStarted
    val avgMs: Long get() = if (timedWins == 0) 0L else totalWinMs / timedWins

    fun encode() = listOf(started, won, rateStarted, rateWon, perfect, noHint, bestMs, totalWinMs, timedWins, playMs, streak, bestStreak)
        .joinToString(",")

    fun decode(s: String) {
        val v = s.split(",")
        if (v.size < 12) return
        started = v[0].toInt(); won = v[1].toInt(); rateStarted = v[2].toInt(); rateWon = v[3].toInt()
        perfect = v[4].toInt(); noHint = v[5].toInt(); bestMs = v[6].toLong(); totalWinMs = v[7].toLong()
        timedWins = v[8].toInt(); playMs = v[9].toLong(); streak = v[10].toInt(); bestStreak = v[11].toInt()
    }
}

/** Oyuncu profili: yıldızlar, temalar, ses ayarı ve istatistikler. */
class Profile(
    private val prefs: SharedPreferences?,
    private val today: () -> Int = { dayOf(LocalDate.now()) }
) {
    companion object {
        fun dayOf(d: LocalDate) = d.year * 10000 + d.monthValue * 100 + d.dayOfMonth
        fun dateOf(day: Int): LocalDate = LocalDate.of(day / 10000, (day / 100) % 100, day % 100)
        fun prevDay(day: Int) = dayOf(dateOf(day).minusDays(1))
        /** "Tümü" istatistiklerinin dizideki yeri */
        val ALL = Difficulty.values().size
    }

    var stars = 0
        private set
    val unlocked = linkedSetOf("pastel", "gece")
    var themeId = "pastel"
        private set
    var soundOn = true

    /** Zorluk başına istatistik; son eleman tüm zorlukların toplamı. */
    private val stats = Array(Difficulty.values().size + 1) { DiffStats() }

    // Günlük oyun serisi
    var lastDay = 0
        private set
    private var dayStreak = 0
    var bestDayStreak = 0
        private set
    /** gün -> çözülen bulmaca (son 30 gün) */
    private val daily = LinkedHashMap<Int, Int>()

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

    // ---------------- İstatistikler ----------------

    fun stats(d: Difficulty) = stats[d.ordinal]
    fun allStats() = stats[ALL]
    fun solved(d: Difficulty) = stats[d.ordinal].won
    fun best(d: Difficulty) = stats[d.ordinal].bestMs

    /** Art arda oynanan gün sayısı (bugün ya da dün oynandıysa sürer). */
    fun dayStreakNow(): Int {
        val t = today()
        return if (lastDay == t || lastDay == prevDay(t)) dayStreak else 0
    }

    fun solvedOn(day: Int) = daily[day] ?: 0
    fun solvedToday() = solvedOn(today())

    /** Son 7 gün (eskiden yeniye): gün ve çözülen sayısı. */
    fun lastWeek(): List<Pair<Int, Int>> {
        val res = ArrayList<Pair<Int, Int>>()
        var d = dateOf(today()).minusDays(6)
        repeat(7) {
            val k = dayOf(d)
            res.add(Pair(k, solvedOn(k)))
            d = d.plusDays(1)
        }
        return res
    }

    private fun touchDay() {
        val t = today()
        if (lastDay == t) return
        dayStreak = if (lastDay == prevDay(t)) dayStreak + 1 else 1
        if (dayStreak > bestDayStreak) bestDayStreak = dayStreak
        lastDay = t
    }

    private fun both(d: Difficulty, f: (DiffStats) -> Unit) {
        f(stats[d.ordinal])
        f(stats[ALL])
    }

    /** Yeni bir oyun (ya da aynı bulmacanın baştan denemesi) başladı. */
    fun onGameStarted(d: Difficulty) {
        both(d) { it.started++; it.rateStarted++ }
        touchDay()
        save()
    }

    /** Oyun kazanılmadan bitti ya da bırakıldı: seri bozulur. */
    fun onGameLost(d: Difficulty, ms: Long) {
        both(d) { it.streak = 0; it.playMs += ms }
        save()
    }

    class Win(val stars: Int, val newBest: Boolean, val noMistakeBonus: Boolean)

    /** Bulmaca çözülünce çağrılır. Hatasız ve ipuçsuz çözüm +1 yıldız bonus. */
    fun onSolved(d: Difficulty, ms: Long, mistakes: Int, hints: Int): Win {
        val s = stats[d.ordinal]
        val newBest = s.bestMs == 0L || ms < s.bestMs
        both(d) {
            it.won++
            it.rateWon++
            if (mistakes == 0) it.perfect++
            if (hints == 0) it.noHint++
            it.totalWinMs += ms
            it.timedWins++
            it.playMs += ms
            it.streak++
            if (it.streak > it.bestStreak) it.bestStreak = it.streak
        }
        if (newBest) s.bestMs = ms
        val t = today()
        daily[t] = (daily[t] ?: 0) + 1
        touchDay()
        val perfect = mistakes == 0 && hints == 0
        val earned = d.stars + if (perfect) 1 else 0
        stars += earned
        save()
        return Win(earned, newBest, perfect)
    }

    /** İstatistikleri sıfırlar (yıldızlar ve temalar korunur). */
    fun resetStats() {
        for (i in stats.indices) stats[i] = DiffStats()
        daily.clear()
        lastDay = 0
        dayStreak = 0
        bestDayStreak = 0
        save()
    }

    // ---------------- Kayıt ----------------

    fun save() {
        val p = prefs ?: return
        // Son 30 günü tut
        val cutoff = dayOf(dateOf(today()).minusDays(30))
        daily.keys.filter { it < cutoff }.forEach { daily.remove(it) }
        p.edit()
            .putInt("pr_stars", stars)
            .putString("pr_unlocked", unlocked.joinToString(","))
            .putString("pr_theme", themeId)
            .putBoolean("pr_sound", soundOn)
            .putString("st_v2", stats.joinToString(";") { it.encode() })
            .putString("st_daily", daily.entries.joinToString(";") { "${it.key}:${it.value}" })
            .putInt("st_lastday", lastDay)
            .putInt("st_daystreak", dayStreak)
            .putInt("st_bestday", bestDayStreak)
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
            val v2 = p.getString("st_v2", null)
            if (v2 != null) {
                v2.split(";").forEachIndexed { i, s -> if (i < stats.size) stats[i].decode(s) }
            } else {
                // Eski sürümden aktar: çözülen sayıları ve en iyi süreler
                val solved = p.getString("pr_solved", null)?.split(",")?.map { it.toInt() } ?: emptyList()
                val best = p.getString("pr_best", null)?.split(",")?.map { it.toLong() } ?: emptyList()
                for (d in Difficulty.values()) {
                    val n = solved.getOrElse(d.ordinal) { 0 }
                    stats[d.ordinal].won = n
                    stats[d.ordinal].bestMs = best.getOrElse(d.ordinal) { 0L }
                    stats[ALL].won += n
                }
            }
            p.getString("st_daily", null)?.split(";")?.filter { it.contains(":") }?.forEach {
                val (k, v) = it.split(":")
                daily[k.toInt()] = v.toInt()
            }
            lastDay = p.getInt("st_lastday", 0)
            dayStreak = p.getInt("st_daystreak", 0)
            bestDayStreak = p.getInt("st_bestday", 0)
        } catch (e: Exception) {
            for (i in stats.indices) stats[i] = DiffStats()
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

/** Uzun süreler için: "3 sa 12 dk" ya da "12 dk". */
fun formatLong(ms: Long): String {
    val min = ms / 60000
    val h = min / 60
    val m = min % 60
    return when {
        h > 0 -> "$h sa $m dk"
        m > 0 -> "$m dk"
        ms > 0 -> "1 dk"
        else -> "0 dk"
    }
}
