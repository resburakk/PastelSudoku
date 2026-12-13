package com.pastelsudoku.oyun

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.TimeInterpolator
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Sudoku oyununun tüm çizimi ve dokunmatik kontrolleri. */
class SudokuView(
    context: Context,
    private val game: SudokuGame,
    private val profile: Profile,
    private val sounds: Sounds?
) : View(context) {

    /** Tema değişince (durum çubuğu renkleri için). */
    var onThemeChanged: (() -> Unit)? = null
    /** Geri tuşuyla kapatılabilen bir panel açılıp kapanınca. */
    var onBackStateChanged: ((Boolean) -> Unit)? = null

    // ---------- Yerleşim ----------
    private var areaLeft = 0f
    private var areaTop = 0f
    private var areaW = 0f
    private var areaH = 0f
    private var margin = 0f
    private var topBarBottom = 0f
    private var infoTop = 0f
    private var infoBottom = 0f
    private var boardLeft = 0f
    private var boardTop = 0f
    private var boardSize = 0f
    private var pad = 0f
    private var boxGap = 0f
    private var cell = 0f
    private var actTop = 0f
    private var actH = 0f
    private val soundRect = RectF()
    private val themeRect = RectF()
    private val pauseRect = RectF()
    private val newRect = RectF()
    private val actRects = Array(4) { RectF() }
    private val keyRects = Array(9) { RectF() }

    // ---------- Boyalar ----------
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 700, false)
    }
    private val digitPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, 600, false)
    }
    private val tmp = RectF()
    private val hit = RectF()
    private val path = Path()

    // ---------- Oyun durumu ----------
    private var selected = -1
    private var notesMode = false
    private var generating = false

    // Süre sayacı
    private var running = false
    private var lastTick = 0L
    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (running) postDelayed(this, 250)
        }
    }

    // ---------- Efektler ----------
    private var popCell = -1
    private var popT = 1f
    private var shakeCell = -1
    private var shakeT = 1f
    private val waveDelay = FloatArray(81) { -1f }
    private val waveColor = IntArray(81)
    private var waveT = 1f
    private var waveAnim: ValueAnimator? = null
    private var bannerText: String? = null
    private var bannerT = 1f
    private var bannerAnim: ValueAnimator? = null

    // ---------- Paneller ----------
    private enum class Panel { NONE, NEW_GAME, THEMES, PAUSE, WIN, FAIL }
    private var panel = Panel.NONE
    private var panelT = 0f
    private var panelAnim: ValueAnimator? = null
    private val panelCard = RectF()
    private class Btn(val rect: RectF, val action: () -> Unit)
    private val panelButtons = mutableListOf<Btn>()
    private var panelMsg: String? = null
    private var panelMsgColor = 0
    private var panelMsgT = 1f
    private var lastWin: Profile.Win? = null

    init {
        isHapticFeedbackEnabled = true
        Palette.theme = profile.theme
        sounds?.enabled = profile.soundOn
        when {
            !game.hasGame || game.solved -> showPanel(Panel.NEW_GAME, animate = false)
            game.failed -> showPanel(Panel.FAIL, animate = false)
        }
    }

    // =====================================================================
    // Yaşam döngüsü ve süre
    // =====================================================================

    fun onHostResume() {
        running = true
        lastTick = System.nanoTime()
        removeCallbacks(ticker)
        postDelayed(ticker, 250)
    }

    fun onHostPause() {
        tick()
        running = false
        removeCallbacks(ticker)
    }

    private val timerActive: Boolean
        get() = running && game.hasGame && !game.isOver && !generating &&
            (panel == Panel.NONE || panel == Panel.THEMES)

    private fun tick() {
        val now = System.nanoTime()
        val dt = (now - lastTick) / 1_000_000
        lastTick = now
        if (timerActive && dt in 0..5000) {
            val before = game.elapsedMs / 1000
            game.elapsedMs += dt
            if (game.elapsedMs / 1000 != before) invalidate()
        }
    }

    // =====================================================================
    // Yerleşim
    // =====================================================================

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeLayout()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        computeLayout()
    }

    private fun computeLayout() {
        areaLeft = paddingLeft.toFloat()
        areaTop = paddingTop.toFloat()
        areaW = (width - paddingLeft - paddingRight).toFloat()
        areaH = (height - paddingTop - paddingBottom).toFloat()
        if (areaW <= 0f || areaH <= 0f) return

        margin = areaW * 0.045f
        val barH = areaH * 0.07f
        topBarBottom = areaTop + barH
        val btn = min(barH * 0.8f, areaW * 0.115f)
        val bcy = areaTop + barH * 0.55f
        val gap = btn * 0.3f
        soundRect.set(areaLeft + margin, bcy - btn / 2f, areaLeft + margin + btn, bcy + btn / 2f)
        themeRect.set(soundRect.right + gap, soundRect.top, soundRect.right + gap + btn, soundRect.bottom)
        val right = areaLeft + areaW - margin
        newRect.set(right - btn, bcy - btn / 2f, right, bcy + btn / 2f)
        pauseRect.set(newRect.left - gap - btn, newRect.top, newRect.left - gap, newRect.bottom)

        val infoH = areaH * 0.06f
        boardSize = min(areaW - margin * 2f, areaH * 0.52f)
        actH = min(areaH * 0.1f, areaW * 0.2f)
        val kgap = areaW * 0.012f
        val keyW = (areaW - margin * 2f - kgap * 8f) / 9f
        val keyH = min(keyW * 1.55f, areaH * 0.105f)
        val used = barH + infoH + boardSize + actH + keyH
        // Kalan boşluğu bölümler arasına paylaştır (ağırlıklar toplamı 3.1)
        val g = max(areaH * 0.004f, (areaH - used) / 3.1f)

        infoTop = topBarBottom + g * 0.45f
        infoBottom = infoTop + infoH
        boardTop = infoBottom + g * 0.15f
        boardLeft = areaLeft + (areaW - boardSize) / 2f
        pad = boardSize * 0.022f
        boxGap = boardSize * 0.022f
        cell = (boardSize - pad * 2f - boxGap * 2f) / 9f

        actTop = boardTop + boardSize + g * 0.9f
        val slot = (areaW - margin * 2f) / 4f
        for (i in 0 until 4) {
            actRects[i].set(areaLeft + margin + slot * i, actTop, areaLeft + margin + slot * (i + 1), actTop + actH)
        }
        val keyTop = actTop + actH + g * 0.8f
        for (i in 0 until 9) {
            val l = areaLeft + margin + i * (keyW + kgap)
            keyRects[i].set(l, keyTop, l + keyW, keyTop + keyH)
        }
    }

    private fun cellX(c: Int) = boardLeft + pad + c * cell + (c / 3) * boxGap
    private fun cellY(r: Int) = boardTop + pad + r * cell + (r / 3) * boxGap

    private fun cellAt(x: Float, y: Float): Int {
        if (x < boardLeft || x > boardLeft + boardSize || y < boardTop || y > boardTop + boardSize) return -1
        var col = -1
        var row = -1
        var bestDx = Float.MAX_VALUE
        var bestDy = Float.MAX_VALUE
        for (k in 0 until 9) {
            val dx = abs(x - (cellX(k) + cell / 2f))
            val dy = abs(y - (cellY(k) + cell / 2f))
            if (dx < bestDx) { bestDx = dx; col = k }
            if (dy < bestDy) { bestDy = dy; row = k }
        }
        return row * 9 + col
    }

    // =====================================================================
    // Çizim
    // =====================================================================

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(Palette.background)
        if (cell <= 0f) computeLayout()
        if (cell <= 0f) return

        drawTopBar(canvas)
        drawInfo(canvas)
        drawBoard(canvas)
        drawActions(canvas)
        drawKeys(canvas)
        drawBanner(canvas)
        panelButtons.clear()
        if (panel != Panel.NONE && panelT > 0f) drawPanel(canvas)
    }

    // ---------------- Üst çubuk ----------------

    private fun drawTopBar(canvas: Canvas) {
        drawRoundButton(canvas, soundRect)
        drawSoundIcon(canvas, soundRect, profile.soundOn)
        drawRoundButton(canvas, themeRect)
        drawThemeIcon(canvas, themeRect)
        drawRoundButton(canvas, pauseRect)
        drawPauseIcon(canvas, pauseRect)
        drawRoundButton(canvas, newRect)
        drawPlusIcon(canvas, newRect)

        // Yıldız sayacı
        val cx = areaLeft + areaW / 2f
        val cy = soundRect.centerY()
        val pillH = soundRect.height() * 0.78f
        textPaint.textSize = pillH * 0.52f
        textPaint.textAlign = Paint.Align.LEFT
        val label = profile.stars.toString()
        val tw = textPaint.measureText(label)
        val starR = pillH * 0.27f
        val inner = starR * 2f + pillH * 0.18f + tw
        val pillW = inner + pillH * 0.8f
        paint.color = Palette.emptyCell
        tmp.set(cx - pillW / 2f, cy - pillH / 2f, cx + pillW / 2f, cy + pillH / 2f)
        canvas.drawRoundRect(tmp, pillH / 2f, pillH / 2f, paint)
        val startX = cx - inner / 2f
        drawStar(canvas, startX + starR, cy, starR, Palette.gold)
        textPaint.color = Palette.text
        canvas.drawText(label, startX + starR * 2f + pillH * 0.18f, cy + textPaint.textSize * 0.36f, textPaint)
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun drawInfo(canvas: Canvas) {
        val cy = (infoTop + infoBottom) / 2f
        val size = min(areaW * 0.042f, (infoBottom - infoTop) * 0.5f)
        textPaint.textSize = size
        val base = cy + size * 0.36f

        // Zorluk
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.text
        canvas.drawText(if (game.hasGame) game.difficulty.label else "", areaLeft + margin, base, textPaint)

        // Hatalar
        textPaint.textAlign = Paint.Align.CENTER
        val cx = areaLeft + areaW / 2f
        val dots = SudokuGame.MAX_MISTAKES
        val r = size * 0.26f
        val label = "Hata"
        textPaint.color = Palette.textSoft
        val lw = textPaint.measureText(label)
        val totalW = lw + size * 0.45f + dots * r * 2f + (dots - 1) * r * 1.1f
        var x = cx - totalW / 2f
        textPaint.textAlign = Paint.Align.LEFT
        canvas.drawText(label, x, base, textPaint)
        x += lw + size * 0.45f + r
        for (k in 0 until dots) {
            paint.color = if (k < game.mistakes) Palette.errorDigit else Palette.emptyCell
            canvas.drawCircle(x, cy, r, paint)
            x += r * 3.1f
        }

        // Süre
        textPaint.textAlign = Paint.Align.RIGHT
        textPaint.color = Palette.text
        canvas.drawText(formatTime(game.elapsedMs), areaLeft + areaW - margin, base, textPaint)
        textPaint.textAlign = Paint.Align.CENTER
    }

    // ---------------- Tahta ----------------

    private fun drawBoard(canvas: Canvas) {
        paint.color = Palette.board
        tmp.set(boardLeft, boardTop, boardLeft + boardSize, boardTop + boardSize)
        canvas.drawRoundRect(tmp, boardSize * 0.035f, boardSize * 0.035f, paint)

        val hide = !game.hasGame || panel == Panel.PAUSE || (panel == Panel.NEW_GAME && !game.hasGame)
        val sel = if (hide || game.isOver) -1 else selected
        val selDigit = if (sel >= 0) game.values[sel] else 0
        val selR = if (sel >= 0) Sudoku.row(sel) else -1
        val selC = if (sel >= 0) Sudoku.col(sel) else -1
        val selB = if (sel >= 0) Sudoku.box(sel) else -1

        for (i in 0 until 81) {
            val r = Sudoku.row(i)
            val c = Sudoku.col(i)
            var x = cellX(c)
            val y = cellY(r)
            if (i == shakeCell && shakeT < 1f) {
                x += sin(shakeT * PI * 6).toFloat() * cell * 0.08f * (1f - shakeT)
            }
            val v = if (hide) 0 else game.values[i]
            val wrong = !hide && game.isWrong(i)

            var fill = Palette.emptyCell
            if (sel >= 0) {
                when {
                    i == sel -> fill = Palette.selectFill
                    wrong -> fill = Palette.mix(Palette.emptyCell, Palette.block(6), 0.35f)
                    selDigit != 0 && v == selDigit -> fill = Palette.sameFill
                    r == selR || c == selC || Sudoku.box(i) == selB -> fill = Palette.peerFill
                }
            } else if (wrong) {
                fill = Palette.mix(Palette.emptyCell, Palette.block(6), 0.35f)
            }
            // Tamamlanan satır/sütun/kutu dalgası
            if (waveT < 1f && waveDelay[i] >= 0f) {
                val local = ((waveT - waveDelay[i]) / 0.45f).coerceIn(0f, 1f)
                val k = sin(PI * local).toFloat()
                if (k > 0f) fill = Palette.mix(fill, waveColor[i], k * 0.85f)
            }

            val inset = cell * 0.04f
            paint.color = fill
            tmp.set(x + inset, y + inset, x + cell - inset, y + cell - inset)
            canvas.drawRoundRect(tmp, cell * 0.18f, cell * 0.18f, paint)

            if (v != 0) {
                var size = cell * 0.6f
                if (i == popCell && popT < 1f) size *= 1f + 0.28f * sin(PI * popT).toFloat()
                digitPaint.textSize = size
                digitPaint.color = when {
                    i == sel -> Palette.darker(Palette.selectFill, 0.68f)
                    wrong -> Palette.errorDigit
                    game.isGiven(i) -> Palette.text
                    else -> Palette.userDigit
                }
                canvas.drawText(v.toString(), x + cell / 2f, y + cell / 2f + cell * 0.6f * 0.36f, digitPaint)
            } else if (!hide && game.notes[i] != 0) {
                val n = game.notes[i]
                val sub = cell / 3f
                digitPaint.textSize = cell * 0.25f
                for (d in 1..9) {
                    if (n and (1 shl d) == 0) continue
                    val sx = x + ((d - 1) % 3) * sub + sub / 2f
                    val sy = y + ((d - 1) / 3) * sub + sub / 2f
                    if (d == selDigit) {
                        paint.color = Palette.sameFill
                        canvas.drawCircle(sx, sy, sub * 0.42f, paint)
                        digitPaint.color = Palette.text
                    } else {
                        digitPaint.color = if (i == sel) Palette.darker(Palette.selectFill, 0.55f) else Palette.textSoft
                    }
                    canvas.drawText(d.toString(), sx, sy + cell * 0.25f * 0.36f, digitPaint)
                }
            }
        }

        // 3x3 kutuları ayıran çizgiler
        strokePaint.color = Palette.mix(Palette.board, Palette.textSoft, if (Palette.dark) 0.5f else 0.6f)
        strokePaint.strokeWidth = boxGap * 0.5f
        val start = boardTop + pad + cell * 0.08f
        val end = boardTop + boardSize - pad - cell * 0.08f
        val startX = boardLeft + pad + cell * 0.08f
        val endX = boardLeft + boardSize - pad - cell * 0.08f
        for (k in 1..2) {
            val lx = cellX(k * 3) - boxGap / 2f
            canvas.drawLine(lx, start, lx, end, strokePaint)
            val ly = cellY(k * 3) - boxGap / 2f
            canvas.drawLine(startX, ly, endX, ly, strokePaint)
        }
    }

    // ---------------- Eylem düğmeleri ----------------

    private fun drawActions(canvas: Canvas) {
        val labels = arrayOf("Geri Al", "Sil", "Not", "İpucu")
        for (k in 0 until 4) {
            val rct = actRects[k]
            val r = min(rct.width() * 0.26f, rct.height() * 0.34f)
            val cx = rct.centerX()
            val cy = rct.top + r
            val enabled = when (k) {
                0 -> game.canUndo
                3 -> game.hintsLeft > 0 && !game.isOver
                else -> !game.isOver
            }
            val active = k == 2 && notesMode
            paint.color = if (active) Palette.selectFill else Palette.emptyCell
            canvas.drawCircle(cx, cy, r, paint)
            val ic = if (!enabled) Palette.textSoft else if (active) Palette.darker(Palette.selectFill, 0.68f) else Palette.text
            when (k) {
                0 -> drawUndoIcon(canvas, cx, cy, r, ic)
                1 -> drawEraseIcon(canvas, cx, cy, r, ic)
                2 -> drawPencilIcon(canvas, cx, cy, r, ic)
                3 -> drawBulbIcon(canvas, cx, cy, r, ic)
            }
            // Rozetler
            if (k == 2 || k == 3) {
                val text = if (k == 2) (if (notesMode) "AÇIK" else "KAPALI") else game.hintsLeft.toString()
                textPaint.textSize = r * 0.38f
                val bw = max(textPaint.measureText(text) + r * 0.36f, r * 0.62f)
                val bh = r * 0.58f
                val bx = cx + r * 0.62f
                val by = cy - r * 0.72f
                paint.color = Palette.background
                tmp.set(bx - bw / 2f - r * 0.08f, by - bh / 2f - r * 0.08f, bx + bw / 2f + r * 0.08f, by + bh / 2f + r * 0.08f)
                canvas.drawRoundRect(tmp, bh, bh, paint)
                paint.color = if (k == 2 && notesMode) Palette.accent
                else if (k == 3 && game.hintsLeft > 0) Palette.gold else Palette.textSoft
                tmp.set(bx - bw / 2f, by - bh / 2f, bx + bw / 2f, by + bh / 2f)
                canvas.drawRoundRect(tmp, bh / 2f, bh / 2f, paint)
                textPaint.color = Palette.background
                canvas.drawText(text, bx, by + textPaint.textSize * 0.36f, textPaint)
            }
            textPaint.textSize = min(r * 0.46f, areaW * 0.034f)
            textPaint.color = if (enabled) Palette.text else Palette.textSoft
            canvas.drawText(labels[k], cx, cy + r + textPaint.textSize * 1.3f, textPaint)
        }
    }

    // ---------------- Rakam tuşları ----------------

    private fun drawKeys(canvas: Canvas) {
        for (d in 1..9) {
            val rct = keyRects[d - 1]
            val left = 9 - game.countCorrect(d)
            val done = game.hasGame && left <= 0
            val rad = rct.width() * 0.28f
            // gölge + yüzey
            paint.color = Palette.shadow
            tmp.set(rct.left, rct.top + rct.height() * 0.05f, rct.right, rct.bottom + rct.height() * 0.05f)
            canvas.drawRoundRect(tmp, rad, rad, paint)
            paint.color = if (done) Palette.board else Palette.card
            canvas.drawRoundRect(rct, rad, rad, paint)
            if (done) {
                drawCheck(canvas, rct.centerX(), rct.centerY(), rct.width() * 0.28f, Palette.textSoft)
                continue
            }
            val size = if (notesMode) rct.width() * 0.52f else rct.width() * 0.7f
            digitPaint.textSize = size
            digitPaint.color = if (notesMode) Palette.accent else Palette.userDigit
            canvas.drawText(d.toString(), rct.centerX(), rct.top + rct.height() * 0.48f + size * 0.36f, digitPaint)
            textPaint.textSize = rct.width() * 0.25f
            textPaint.color = Palette.textSoft
            canvas.drawText(left.toString(), rct.centerX(), rct.bottom - rct.height() * 0.1f, textPaint)
        }
    }

    // ---------------- Bildirim ----------------

    private fun drawBanner(canvas: Canvas) {
        val text = bannerText ?: return
        if (bannerT >= 1f) return
        val t = bannerT
        val a = when {
            t < 0.1f -> t / 0.1f
            t > 0.8f -> (1f - t) / 0.2f
            else -> 1f
        }.coerceIn(0f, 1f)
        val cx = areaLeft + areaW / 2f
        val h = (infoBottom - infoTop) * 1.05f
        val cy = (infoTop + infoBottom) / 2f - (1f - a) * h * 0.3f
        textPaint.textSize = h * 0.4f
        val w = textPaint.measureText(text) + h * 1.2f
        val save = canvas.saveLayerAlpha(null, (a * 255f).toInt())
        paint.color = Palette.shadow
        tmp.set(cx - w / 2f, cy - h / 2f + h * 0.07f, cx + w / 2f, cy + h / 2f + h * 0.07f)
        canvas.drawRoundRect(tmp, h / 2f, h / 2f, paint)
        paint.color = Palette.card
        tmp.set(cx - w / 2f, cy - h / 2f, cx + w / 2f, cy + h / 2f)
        canvas.drawRoundRect(tmp, h / 2f, h / 2f, paint)
        textPaint.color = Palette.text
        canvas.drawText(text, cx, cy + textPaint.textSize * 0.36f, textPaint)
        canvas.restoreToCount(save)
    }

    // ---------------- Simgeler ----------------

    private fun drawRoundButton(canvas: Canvas, r: RectF) {
        paint.color = Palette.emptyCell
        canvas.drawCircle(r.centerX(), r.centerY(), r.width() / 2f, paint)
    }

    private fun drawSoundIcon(canvas: Canvas, rect: RectF, on: Boolean) {
        val s = rect.width()
        val cx = rect.centerX() - s * 0.08f
        val cy = rect.centerY()
        paint.color = Palette.text
        path.reset()
        path.moveTo(cx - s * 0.2f, cy - s * 0.08f)
        path.lineTo(cx - s * 0.1f, cy - s * 0.08f)
        path.lineTo(cx + s * 0.04f, cy - s * 0.2f)
        path.lineTo(cx + s * 0.04f, cy + s * 0.2f)
        path.lineTo(cx - s * 0.1f, cy + s * 0.08f)
        path.lineTo(cx - s * 0.2f, cy + s * 0.08f)
        path.close()
        canvas.drawPath(path, paint)
        strokePaint.color = Palette.text
        strokePaint.strokeWidth = s * 0.06f
        if (on) {
            for (k in 1..2) {
                val rr = s * (0.1f + 0.1f * k)
                tmp.set(cx + s * 0.04f - rr, cy - rr, cx + s * 0.04f + rr, cy + rr)
                canvas.drawArc(tmp, -40f, 80f, false, strokePaint)
            }
        } else {
            val x0 = cx + s * 0.13f
            val d = s * 0.09f
            canvas.drawLine(x0, cy - d, x0 + d * 2f, cy + d, strokePaint)
            canvas.drawLine(x0, cy + d, x0 + d * 2f, cy - d, strokePaint)
        }
    }

    private fun drawThemeIcon(canvas: Canvas, rect: RectF) {
        val s = rect.width()
        val d = s * 0.13f
        val r = s * 0.11f
        val cx = rect.centerX()
        val cy = rect.centerY()
        val pos = arrayOf(floatArrayOf(-d, -d), floatArrayOf(d, -d), floatArrayOf(-d, d), floatArrayOf(d, d))
        val idx = intArrayOf(0, 4, 2, 5)
        for (k in 0 until 4) {
            paint.color = Palette.block(idx[k])
            canvas.drawCircle(cx + pos[k][0], cy + pos[k][1], r, paint)
        }
    }

    private fun drawPauseIcon(canvas: Canvas, rect: RectF) {
        val s = rect.width()
        val cx = rect.centerX()
        val cy = rect.centerY()
        paint.color = Palette.text
        val w = s * 0.085f
        val h = s * 0.19f
        for (dx in floatArrayOf(-s * 0.08f, s * 0.08f)) {
            tmp.set(cx + dx - w / 2f, cy - h, cx + dx + w / 2f, cy + h)
            canvas.drawRoundRect(tmp, w / 2f, w / 2f, paint)
        }
    }

    private fun drawPlusIcon(canvas: Canvas, rect: RectF) {
        val s = rect.width()
        val cx = rect.centerX()
        val cy = rect.centerY()
        strokePaint.color = Palette.text
        strokePaint.strokeWidth = s * 0.08f
        val h = s * 0.19f
        canvas.drawLine(cx - h, cy, cx + h, cy, strokePaint)
        canvas.drawLine(cx, cy - h, cx, cy + h, strokePaint)
    }

    private fun drawUndoIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        val rr = r * 0.4f
        strokePaint.color = color
        strokePaint.strokeWidth = r * 0.13f
        tmp.set(cx - rr, cy - rr, cx + rr, cy + rr)
        canvas.drawArc(tmp, 200f, 250f, false, strokePaint)
        // Ok ucu (yayın başında, saat yönünün tersini gösterir)
        val a = Math.toRadians(200.0)
        val ex = cx + rr * cos(a).toFloat()
        val ey = cy + rr * sin(a).toFloat()
        val tx = sin(a).toFloat()
        val ty = -cos(a).toFloat()
        val nx = cos(a).toFloat()
        val ny = sin(a).toFloat()
        val h = r * 0.24f
        val w = r * 0.2f
        path.reset()
        path.moveTo(ex + tx * h, ey + ty * h)
        path.lineTo(ex + nx * w, ey + ny * w)
        path.lineTo(ex - nx * w, ey - ny * w)
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun drawEraseIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = r * 0.11f
        val w = r * 0.52f
        val h = r * 0.34f
        path.reset()
        path.moveTo(cx - w, cy)
        path.lineTo(cx - w * 0.45f, cy - h)
        path.lineTo(cx + w, cy - h)
        path.lineTo(cx + w, cy + h)
        path.lineTo(cx - w * 0.45f, cy + h)
        path.close()
        canvas.drawPath(path, strokePaint)
        val xc = cx + w * 0.3f
        val d = h * 0.45f
        canvas.drawLine(xc - d, cy - d, xc + d, cy + d, strokePaint)
        canvas.drawLine(xc - d, cy + d, xc + d, cy - d, strokePaint)
    }

    private fun drawPencilIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        // 45° eğik kalem
        val ux = 0.7071f
        val uy = -0.7071f
        val px = -uy
        val py = ux
        val len = r * 0.55f
        val half = r * 0.15f
        fun pt(a: Float, b: Float) = floatArrayOf(cx + ux * a + px * b, cy + uy * a + py * b)
        val tail1 = pt(len, -half)
        val tail2 = pt(len, half)
        val body1 = pt(-len * 0.45f, half)
        val body2 = pt(-len * 0.45f, -half)
        val tip = pt(-len, 0f)
        paint.color = color
        path.reset()
        path.moveTo(tail1[0], tail1[1])
        path.lineTo(tail2[0], tail2[1])
        path.lineTo(body1[0], body1[1])
        path.lineTo(tip[0], tip[1])
        path.lineTo(body2[0], body2[1])
        path.close()
        canvas.drawPath(path, paint)
        // Silgi çizgisi
        strokePaint.color = if (notesMode) Palette.selectFill else Palette.emptyCell
        strokePaint.strokeWidth = r * 0.06f
        val e1 = pt(len * 0.62f, -half)
        val e2 = pt(len * 0.62f, half)
        canvas.drawLine(e1[0], e1[1], e2[0], e2[1], strokePaint)
    }

    private fun drawBulbIcon(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        paint.color = color
        val br = r * 0.3f
        val by = cy - r * 0.1f
        canvas.drawCircle(cx, by, br, paint)
        path.reset()
        path.moveTo(cx - br * 0.75f, by + br * 0.55f)
        path.lineTo(cx + br * 0.75f, by + br * 0.55f)
        path.lineTo(cx + br * 0.5f, by + br * 1.25f)
        path.lineTo(cx - br * 0.5f, by + br * 1.25f)
        path.close()
        canvas.drawPath(path, paint)
        tmp.set(cx - br * 0.5f, by + br * 1.4f, cx + br * 0.5f, by + br * 1.72f)
        canvas.drawRoundRect(tmp, br * 0.15f, br * 0.15f, paint)
    }

    private fun drawStar(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        path.reset()
        for (k in 0 until 10) {
            val rr = if (k % 2 == 0) r else r * 0.48f
            val a = -PI / 2 + k * PI / 5
            val x = cx + rr * cos(a).toFloat()
            val y = cy + rr * sin(a).toFloat()
            if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
        paint.color = color
        canvas.drawPath(path, paint)
    }

    private fun drawCheck(canvas: Canvas, cx: Float, cy: Float, r: Float, color: Int) {
        strokePaint.color = color
        strokePaint.strokeWidth = r * 0.28f
        path.reset()
        path.moveTo(cx - r * 0.5f, cy + r * 0.02f)
        path.lineTo(cx - r * 0.12f, cy + r * 0.4f)
        path.lineTo(cx + r * 0.55f, cy - r * 0.38f)
        canvas.drawPath(path, strokePaint)
    }

    // =====================================================================
    // Paneller
    // =====================================================================

    private fun drawCard(canvas: Canvas, l: Float, t: Float, r: Float, b: Float, radius: Float) {
        paint.color = Palette.shadow
        tmp.set(l, t + (b - t) * 0.015f, r, b + (b - t) * 0.015f)
        canvas.drawRoundRect(tmp, radius, radius, paint)
        paint.color = Palette.card
        tmp.set(l, t, r, b)
        canvas.drawRoundRect(tmp, radius, radius, paint)
    }

    private fun pillButton(canvas: Canvas, rect: RectF, label: String, size: Float, primary: Boolean, action: () -> Unit) {
        val bh = rect.height()
        val base = if (primary) Palette.button else Palette.emptyCell
        paint.color = Palette.darker(base, 0.12f)
        tmp.set(rect.left, rect.top, rect.right, rect.bottom + bh * 0.08f)
        canvas.drawRoundRect(tmp, bh / 2f, bh / 2f, paint)
        paint.color = base
        canvas.drawRoundRect(rect, bh / 2f, bh / 2f, paint)
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = if (primary) Palette.darker(Palette.button, 0.68f) else Palette.text
        textPaint.textSize = fitText(label, rect.width() * 0.86f, size)
        canvas.drawText(label, rect.centerX(), rect.centerY() + textPaint.textSize * 0.36f, textPaint)
        panelButtons.add(Btn(RectF().apply { set(rect) }, action))
    }

    private fun drawPanel(canvas: Canvas) {
        val save = canvas.saveLayerAlpha(null, (panelT * 255f).toInt().coerceIn(0, 255))
        paint.color = Palette.background
        paint.alpha = 232
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.alpha = 255
        when (panel) {
            Panel.NEW_GAME -> drawNewGamePanel(canvas)
            Panel.THEMES -> drawThemesPanel(canvas)
            Panel.PAUSE -> drawPausePanel(canvas)
            Panel.WIN -> drawWinPanel(canvas)
            Panel.FAIL -> drawFailPanel(canvas)
            Panel.NONE -> {}
        }
        canvas.restoreToCount(save)
    }

    private fun cardTop(ch: Float) = areaTop + (areaH - ch) / 2f + (1f - panelT) * areaH * 0.04f

    private fun drawTitle(canvas: Canvas, text: String, cx: Float, y: Float, size: Float) {
        textPaint.textAlign = Paint.Align.CENTER
        textPaint.color = Palette.text
        textPaint.textSize = size
        canvas.drawText(text, cx, y, textPaint)
    }

    private fun drawNewGamePanel(canvas: Canvas) {
        val cw = areaW * 0.88f
        val pdg = cw * 0.06f
        val titleH = cw * 0.12f
        val rowH = cw * 0.18f
        val gap = cw * 0.03f
        val canCancel = game.hasGame && !game.isOver
        val noteH = if (canCancel) cw * 0.07f else 0f
        val btnH = cw * 0.12f
        val ch = pdg + titleH + noteH + (rowH + gap) * 4 + (if (canCancel) btnH + gap else 0f) + pdg * 0.6f
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        val left = cx - cw / 2f
        panelCard.set(left, top, left + cw, top + ch)
        drawCard(canvas, left, top, left + cw, top + ch, cw * 0.07f)
        drawTitle(canvas, "Yeni Oyun", cx, top + pdg + titleH * 0.62f, cw * 0.075f)

        var y = top + pdg + titleH
        if (canCancel) {
            textPaint.textSize = cw * 0.036f
            textPaint.color = Palette.textSoft
            canvas.drawText("Devam eden oyun silinecek", cx, y + noteH * 0.35f, textPaint)
            y += noteH
        }
        val colors = intArrayOf(3, 4, 1, 0)
        for ((k, d) in Difficulty.values().withIndex()) {
            val r = RectF().apply { set(left + pdg, y, left + cw - pdg, y + rowH) }
            paint.color = Palette.board
            canvas.drawRoundRect(r, rowH * 0.25f, rowH * 0.25f, paint)
            // Renkli işaret
            val mr = rowH * 0.2f
            val mx = r.left + rowH * 0.18f + mr
            paint.color = Palette.block(colors[k])
            tmp.set(mx - mr, r.centerY() - mr, mx + mr, r.centerY() + mr)
            canvas.drawRoundRect(tmp, mr * 0.45f, mr * 0.45f, paint)
            textPaint.textAlign = Paint.Align.LEFT
            textPaint.color = Palette.text
            textPaint.textSize = cw * 0.05f
            val tx = mx + mr + rowH * 0.2f
            canvas.drawText(d.label, tx, r.top + rowH * 0.45f, textPaint)
            textPaint.textSize = cw * 0.032f
            textPaint.color = Palette.textSoft
            val best = profile.best(d)
            val stat = "Çözülen ${profile.solved(d)}" + if (best > 0) "  ·  En iyi ${formatTime(best)}" else ""
            canvas.drawText(stat, tx, r.top + rowH * 0.76f, textPaint)
            // Ödül
            textPaint.textAlign = Paint.Align.RIGHT
            textPaint.textSize = cw * 0.042f
            textPaint.color = Palette.gold
            val rew = "+${d.stars}"
            val rx = r.right - rowH * 0.2f
            val sr = textPaint.textSize * 0.45f
            canvas.drawText(rew, rx - sr * 2.4f, r.centerY() + textPaint.textSize * 0.36f, textPaint)
            drawStar(canvas, rx - sr, r.centerY(), sr, Palette.gold)
            textPaint.textAlign = Paint.Align.CENTER
            panelButtons.add(Btn(r) { startNewGame(d) })
            y += rowH + gap
        }
        if (canCancel) {
            val br = RectF().apply { set(cx - cw * 0.25f, y, cx + cw * 0.25f, y + btnH) }
            pillButton(canvas, br, "Vazgeç", cw * 0.048f, false) { closePanel() }
        }
    }

    private fun drawPausePanel(canvas: Canvas) {
        val cw = areaW * 0.78f
        val ch = cw * 0.62f
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        val left = cx - cw / 2f
        panelCard.set(left, top, left + cw, top + ch)
        drawCard(canvas, left, top, left + cw, top + ch, cw * 0.07f)
        drawTitle(canvas, "Duraklatıldı", cx, top + ch * 0.22f, cw * 0.085f)
        textPaint.textSize = cw * 0.045f
        textPaint.color = Palette.textSoft
        canvas.drawText("${game.difficulty.label}  ·  ${formatTime(game.elapsedMs)}  ·  Hata ${game.mistakes}/${SudokuGame.MAX_MISTAKES}", cx, top + ch * 0.42f, textPaint)
        val bh = ch * 0.2f
        val br = RectF().apply { set(cx - cw * 0.3f, top + ch * 0.6f, cx + cw * 0.3f, top + ch * 0.6f + bh) }
        pillButton(canvas, br, "Devam Et", cw * 0.055f, true) {
            sounds?.play(Sounds.Fx.TAP)
            closePanel()
        }
    }

    private fun drawWinPanel(canvas: Canvas) {
        val win = lastWin
        val cw = areaW * 0.82f
        val ch = cw * 1.0f
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        val left = cx - cw / 2f
        panelCard.set(left, top, left + cw, top + ch)
        drawCard(canvas, left, top, left + cw, top + ch, cw * 0.07f)
        drawTitle(canvas, "Tebrikler!", cx, top + ch * 0.15f, cw * 0.095f)
        textPaint.textSize = cw * 0.045f
        textPaint.color = Palette.textSoft
        canvas.drawText("${game.difficulty.label} bulmaca çözüldü", cx, top + ch * 0.25f, textPaint)

        textPaint.textSize = cw * 0.04f
        canvas.drawText("SÜRE", cx, top + ch * 0.37f, textPaint)
        textPaint.color = Palette.text
        textPaint.textSize = cw * 0.13f
        canvas.drawText(formatTime(game.elapsedMs), cx, top + ch * 0.51f, textPaint)

        if (win != null) {
            textPaint.textSize = cw * 0.05f
            if (win.newBest) {
                textPaint.color = Palette.accent
                canvas.drawText("Yeni rekor!", cx, top + ch * 0.6f, textPaint)
            }
            // Yıldız ödülü
            val label = "+${win.stars} yıldız"
            textPaint.textSize = cw * 0.058f
            textPaint.color = Palette.gold
            val sr = textPaint.textSize * 0.5f
            val tw = textPaint.measureText(label)
            val y = top + ch * 0.71f
            val sx = cx - (tw + sr * 2.6f) / 2f
            drawStar(canvas, sx + sr, y - textPaint.textSize * 0.34f, sr, Palette.gold)
            textPaint.textAlign = Paint.Align.LEFT
            canvas.drawText(label, sx + sr * 2.6f, y, textPaint)
            textPaint.textAlign = Paint.Align.CENTER
            if (win.noMistakeBonus) {
                textPaint.textSize = cw * 0.036f
                textPaint.color = Palette.textSoft
                canvas.drawText("Hatasız ve ipuçsuz bonusu dahil", cx, y + cw * 0.06f, textPaint)
            }
        }
        val bh = ch * 0.12f
        val br = RectF().apply { set(cx - cw * 0.32f, top + ch * 0.83f, cx + cw * 0.32f, top + ch * 0.83f + bh) }
        pillButton(canvas, br, "Yeni Oyun", cw * 0.055f, true) {
            sounds?.play(Sounds.Fx.TAP)
            showPanel(Panel.NEW_GAME)
        }
    }

    private fun drawFailPanel(canvas: Canvas) {
        val cw = areaW * 0.82f
        val canSecond = !game.secondChanceUsed
        val ch = cw * (if (canSecond) 0.98f else 0.8f)
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        val left = cx - cw / 2f
        panelCard.set(left, top, left + cw, top + ch)
        drawCard(canvas, left, top, left + cw, top + ch, cw * 0.07f)
        val unit = cw * 0.98f
        drawTitle(canvas, "Hata hakkın bitti", cx, top + unit * 0.15f, cw * 0.08f)
        textPaint.textSize = cw * 0.043f
        textPaint.color = Palette.textSoft
        canvas.drawText("${game.difficulty.label}  ·  ${formatTime(game.elapsedMs)}", cx, top + unit * 0.25f, textPaint)

        val bh = unit * 0.13f
        var y = top + unit * 0.35f
        val bw = cw * 0.34f
        if (canSecond) {
            pillButton(canvas, RectF().apply { set(cx - bw, y, cx + bw, y + bh) }, "İkinci Şans", cw * 0.052f, true) {
                if (game.useSecondChance()) {
                    sounds?.play(Sounds.Fx.HINT)
                    closePanel()
                }
            }
            textPaint.textSize = cw * 0.033f
            textPaint.color = Palette.textSoft
            canvas.drawText("Yanlış rakamlar silinir, 1 hata hakkın olur", cx, y + bh + cw * 0.06f, textPaint)
            y += bh + cw * 0.13f
        }
        pillButton(canvas, RectF().apply { set(cx - bw, y, cx + bw, y + bh) }, "Baştan Başla", cw * 0.052f, !canSecond) {
            sounds?.play(Sounds.Fx.TAP)
            game.restart()
            selected = -1
            closePanel()
        }
        y += bh + cw * 0.05f
        pillButton(canvas, RectF().apply { set(cx - bw, y, cx + bw, y + bh) }, "Yeni Oyun", cw * 0.052f, false) {
            sounds?.play(Sounds.Fx.TAP)
            showPanel(Panel.NEW_GAME)
        }
    }

    private fun drawThemesPanel(canvas: Canvas) {
        val themes = Themes.all
        val cw = areaW * 0.9f
        val pdg = cw * 0.06f
        val gap = cw * 0.035f
        val titleH = cw * 0.11f
        val subH = cw * 0.07f
        val msgH = cw * 0.07f
        val btnH = cw * 0.13f
        val rows = (themes.size + 1) / 2
        val tileW = (cw - pdg * 2f - gap) / 2f
        val fixed = pdg + titleH + subH + msgH + btnH + pdg + gap
        val tileH = min(tileW * 0.8f, (areaH * 0.95f - fixed) / rows - gap)
        val ch = fixed + rows * (tileH + gap)
        val cx = areaLeft + areaW / 2f
        val top = cardTop(ch)
        val left = cx - cw / 2f
        panelCard.set(left, top, left + cw, top + ch)
        drawCard(canvas, left, top, left + cw, top + ch, cw * 0.07f)
        drawTitle(canvas, "Temalar", cx, top + pdg + titleH * 0.7f, cw * 0.072f)

        textPaint.textSize = cw * 0.038f
        val info = "Yıldızların: ${profile.stars}"
        val iw = textPaint.measureText(info)
        val sr = textPaint.textSize * 0.48f
        val iy = top + pdg + titleH + subH * 0.45f
        val startX = cx - (iw + sr * 2.6f) / 2f
        drawStar(canvas, startX + sr, iy - textPaint.textSize * 0.34f, sr, Palette.gold)
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.textSoft
        canvas.drawText(info, startX + sr * 2.6f, iy, textPaint)
        textPaint.textAlign = Paint.Align.CENTER

        var tileTop = top + pdg + titleH + subH + gap * 0.5f
        for ((i, t) in themes.withIndex()) {
            val col = i % 2
            val row = i / 2
            val tl = left + pdg + col * (tileW + gap)
            val tt = tileTop + row * (tileH + gap)
            val r = RectF().apply { set(tl, tt, tl + tileW, tt + tileH) }
            drawThemeTile(canvas, t, r)
            panelButtons.add(Btn(r) { onThemeTile(t) })
        }
        tileTop += rows * (tileH + gap)

        val msg = panelMsg
        if (msg != null && panelMsgT < 1f) {
            val a = if (panelMsgT > 0.75f) (1f - panelMsgT) / 0.25f else 1f
            textPaint.color = panelMsgColor
            textPaint.alpha = (a * 255f).toInt().coerceIn(0, 255)
            textPaint.textSize = fitText(msg, cw - pdg * 2f, cw * 0.042f)
            canvas.drawText(msg, cx, tileTop + msgH * 0.5f, textPaint)
            textPaint.alpha = 255
        }
        val by = tileTop + msgH
        pillButton(canvas, RectF().apply { set(cx - cw * 0.25f, by, cx + cw * 0.25f, by + btnH) }, "Tamam", cw * 0.05f, true) {
            sounds?.play(Sounds.Fx.TAP)
            closePanel()
        }
    }

    private fun drawThemeTile(canvas: Canvas, t: Theme, r: RectF) {
        val selectedTheme = t.id == profile.theme.id
        val unlocked = profile.isUnlocked(t)
        val rad = r.width() * 0.08f

        paint.color = Palette.board
        canvas.drawRoundRect(r, rad, rad, paint)
        if (selectedTheme) {
            strokePaint.color = Palette.accent
            strokePaint.strokeWidth = r.width() * 0.022f
            canvas.drawRoundRect(r, rad, rad, strokePaint)
        }

        // Önizleme: minik sudoku tahtası
        val inset = r.width() * 0.06f
        val pl = r.left + inset
        val pt = r.top + inset
        val pr = r.right - inset
        val pb = r.top + r.height() * 0.66f
        paint.color = t.background
        tmp.set(pl, pt, pr, pb)
        canvas.drawRoundRect(tmp, rad * 0.7f, rad * 0.7f, paint)

        val cols = 6
        val rowsN = 3
        val s = min((pr - pl) * 0.86f / cols, (pb - pt) * 0.82f / rowsN)
        val gl = (pl + pr) / 2f - cols * s / 2f
        val gt = (pt + pb) / 2f - rowsN * s / 2f
        paint.color = t.board
        tmp.set(gl - s * 0.15f, gt - s * 0.15f, gl + cols * s + s * 0.15f, gt + rowsN * s + s * 0.15f)
        canvas.drawRoundRect(tmp, s * 0.3f, s * 0.3f, paint)
        val digits = intArrayOf(5, 0, 3, 0, 7, 0, 0, 8, 0, 2, 0, 0, 1, 0, 0, 0, 9, 4)
        val selIdx = 9
        digitPaint.textSize = s * 0.62f
        for (k in 0 until cols * rowsN) {
            val x = gl + (k % cols) * s
            val y = gt + (k / cols) * s
            paint.color = when {
                k == selIdx -> Palette.blockOf(t, 4)
                k / cols == selIdx / cols -> Palette.mix(t.emptyCell, Palette.blockOf(t, 4), 0.25f)
                else -> t.emptyCell
            }
            tmp.set(x + s * 0.05f, y + s * 0.05f, x + s * 0.95f, y + s * 0.95f)
            canvas.drawRoundRect(tmp, s * 0.2f, s * 0.2f, paint)
            val d = digits[k]
            if (d != 0) {
                digitPaint.color = when {
                    k == selIdx -> Palette.darker(Palette.blockOf(t, 4), 0.68f)
                    k % 4 == 0 -> if (t.dark) Palette.lighter(Palette.blockOf(t, 4), 0.15f) else Palette.darker(Palette.blockOf(t, 4), 0.42f)
                    else -> t.text
                }
                canvas.drawText(d.toString(), x + s / 2f, y + s / 2f + s * 0.62f * 0.36f, digitPaint)
            }
        }
        if (!unlocked) {
            paint.color = Palette.board
            paint.alpha = 120
            tmp.set(pl, pt, pr, pb)
            canvas.drawRoundRect(tmp, rad * 0.7f, rad * 0.7f, paint)
            paint.alpha = 255
        }

        val nameY = r.top + r.height() * 0.81f
        val statY = r.top + r.height() * 0.94f
        textPaint.textAlign = Paint.Align.LEFT
        textPaint.color = Palette.text
        textPaint.textSize = r.width() * 0.085f
        canvas.drawText(t.name, pl, nameY, textPaint)
        textPaint.textSize = r.width() * 0.065f
        when {
            selectedTheme -> {
                textPaint.color = Palette.accent
                canvas.drawText("Seçili", pl, statY, textPaint)
            }
            unlocked -> {
                textPaint.color = Palette.textSoft
                canvas.drawText("Kullan", pl, statY, textPaint)
            }
            else -> {
                val sr = textPaint.textSize * 0.5f
                drawStar(canvas, pl + sr, statY - textPaint.textSize * 0.34f, sr, Palette.gold)
                textPaint.color = if (profile.stars >= t.cost) Palette.gold else Palette.textSoft
                canvas.drawText("${t.cost} ile aç", pl + sr * 2.6f, statY, textPaint)
            }
        }
        textPaint.textAlign = Paint.Align.CENTER
    }

    private fun fitText(text: String, maxW: Float, size: Float): Float {
        textPaint.textSize = size
        val w = textPaint.measureText(text)
        return if (w <= maxW || w <= 0f) size else size * maxW / w
    }

    // =====================================================================
    // Panel yönetimi
    // =====================================================================

    private val panelClosable: Boolean
        get() = when (panel) {
            Panel.THEMES, Panel.PAUSE -> true
            Panel.NEW_GAME -> game.hasGame && !game.isOver
            else -> false
        }

    private fun showPanel(p: Panel, animate: Boolean = true) {
        panel = p
        panelMsg = null
        panelAnim?.cancel()
        if (animate) {
            val from = panelT
            panelAnim = animateValue(220) { panelT = from + (1f - from) * it }
        } else {
            panelT = 1f
        }
        onBackStateChanged?.invoke(panelClosable)
        invalidate()
    }

    /** Geri tuşu / dışarı dokunma: kapatılabilir paneli kapatır. */
    fun closePanel(): Boolean {
        if (panel == Panel.NONE || !panelClosable) return false
        panelAnim?.cancel()
        val from = panelT
        panelAnim = animateValue(180, onEnd = { if (panelT <= 0f) panel = Panel.NONE }) {
            panelT = from * (1f - it)
        }
        lastTick = System.nanoTime()
        onBackStateChanged?.invoke(false)
        return true
    }

    private fun onThemeTile(t: Theme) {
        if (t.id == profile.theme.id) return
        val wasUnlocked = profile.isUnlocked(t)
        if (profile.selectTheme(t)) {
            Palette.theme = profile.theme
            if (wasUnlocked) sounds?.play(Sounds.Fx.TAP)
            else {
                sounds?.play(Sounds.Fx.WIN, 0.7f)
                showPanelMsg("${t.name} teması açıldı!", Palette.accent)
            }
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            onThemeChanged?.invoke()
        } else {
            sounds?.play(Sounds.Fx.WRONG, 0.7f)
            performHapticFeedback(HapticFeedbackConstants.REJECT)
            val need = t.cost - profile.stars
            showPanelMsg("$need yıldız daha gerekli. Bulmaca çözerek kazan!", Palette.textSoft)
        }
        invalidate()
    }

    private fun showPanelMsg(text: String, color: Int) {
        panelMsg = text
        panelMsgColor = color
        panelMsgT = 0f
        animateValue(2600, LinearInterpolator()) { panelMsgT = it }
    }

    private fun startNewGame(d: Difficulty) {
        if (generating) return
        sounds?.play(Sounds.Fx.TAP)
        generating = true
        Thread {
            val p = Sudoku.generate(d)
            post {
                game.start(p, d)
                generating = false
                selected = 40
                notesMode = false
                waveT = 1f
                lastTick = System.nanoTime()
                panel = Panel.NEW_GAME // kapatılabilir hale getir
                closePanel()
                // Açılış dalgası
                for (i in 0 until 81) {
                    waveDelay[i] = (Sudoku.row(i) + Sudoku.col(i)) / 16f * 0.5f
                    waveColor[i] = Palette.board
                }
                startWave(700)
            }
        }.start()
        invalidate()
    }

    // =====================================================================
    // Dokunma
    // =====================================================================

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val x = event.x
        val y = event.y

        if (panel != Panel.NONE) {
            if (panelT < 0.6f) return true
            for (b in panelButtons.reversed()) {
                if (b.rect.contains(x, y)) {
                    performClick()
                    b.action()
                    return true
                }
            }
            if (!panelCard.contains(x, y) && panelClosable) {
                sounds?.play(Sounds.Fx.TAP)
                closePanel()
            }
            return true
        }

        when {
            hits(soundRect, x, y) -> {
                performClick()
                profile.soundOn = !profile.soundOn
                sounds?.enabled = profile.soundOn
                profile.save()
                sounds?.play(Sounds.Fx.TAP)
                invalidate()
                return true
            }
            hits(themeRect, x, y) -> {
                performClick(); sounds?.play(Sounds.Fx.TAP); showPanel(Panel.THEMES); return true
            }
            hits(pauseRect, x, y) -> {
                performClick()
                if (game.hasGame && !game.isOver) {
                    tick()
                    sounds?.play(Sounds.Fx.TAP)
                    showPanel(Panel.PAUSE)
                }
                return true
            }
            hits(newRect, x, y) -> {
                performClick(); sounds?.play(Sounds.Fx.TAP); tick(); showPanel(Panel.NEW_GAME); return true
            }
        }
        if (!game.hasGame || game.isOver) return true

        val c = cellAt(x, y)
        if (c >= 0) {
            performClick()
            selected = c
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
            invalidate()
            return true
        }
        for (k in 0 until 4) {
            if (actRects[k].contains(x, y)) {
                performClick()
                onAction(k)
                return true
            }
        }
        for (d in 1..9) {
            hit.set(keyRects[d - 1])
            hit.inset(-hit.width() * 0.06f, -hit.height() * 0.1f)
            if (hit.contains(x, y)) {
                performClick()
                onDigit(d)
                return true
            }
        }
        return true
    }

    private fun hits(r: RectF, x: Float, y: Float): Boolean {
        hit.set(r)
        hit.inset(-r.width() * 0.15f, -r.height() * 0.2f)
        return hit.contains(x, y)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun onAction(k: Int) {
        when (k) {
            0 -> { // Geri al
                val c = game.undoLast()
                if (c >= 0) {
                    selected = c
                    sounds?.play(Sounds.Fx.ERASE, 0.7f)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
            }
            1 -> { // Sil
                if (selected >= 0 && game.erase(selected)) {
                    sounds?.play(Sounds.Fx.ERASE)
                    performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
            }
            2 -> { // Not modu
                notesMode = !notesMode
                sounds?.play(Sounds.Fx.NOTE)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            3 -> { // İpucu
                val res = game.hint(selected)
                if (res != null) {
                    selected = res.first
                    sounds?.play(Sounds.Fx.HINT)
                    pop(res.first)
                    afterCorrect(res.first, res.second)
                } else if (game.hintsLeft <= 0) {
                    showBanner("İpucu hakkın kalmadı")
                    sounds?.play(Sounds.Fx.WRONG, 0.6f)
                }
            }
        }
        invalidate()
    }

    private fun onDigit(d: Int) {
        val s = selected
        if (s < 0) return
        if (game.countCorrect(d) >= 9 && !notesMode) return
        if (notesMode) {
            if (game.toggleNote(s, d)) {
                sounds?.play(Sounds.Fx.NOTE)
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            }
            invalidate()
            return
        }
        val res = game.place(s, d) ?: return
        if (!res.placed) {
            sounds?.play(Sounds.Fx.ERASE)
        } else if (!res.correct) {
            sounds?.play(Sounds.Fx.WRONG)
            performHapticFeedback(HapticFeedbackConstants.REJECT)
            shakeCell = s
            shakeT = 0f
            animateValue(380, LinearInterpolator()) { shakeT = it }
            if (res.failed) {
                tick()
                postDelayed({
                    sounds?.play(Sounds.Fx.GAME_OVER, 0.8f)
                    showPanel(Panel.FAIL)
                }, 500)
            }
        } else {
            sounds?.play(Sounds.Fx.PLACE)
            performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            pop(s)
            afterCorrect(s, res)
        }
        invalidate()
    }

    private fun afterCorrect(cellIdx: Int, res: MoveResult) {
        if (res.solved) {
            tick()
            lastWin = profile.onSolved(game.difficulty, game.elapsedMs, game.mistakes, game.hintsUsed)
            for (i in 0 until 81) {
                val dr = abs(Sudoku.row(i) - Sudoku.row(cellIdx))
                val dc = abs(Sudoku.col(i) - Sudoku.col(cellIdx))
                waveDelay[i] = max(dr, dc) / 8f * 0.55f
                waveColor[i] = Palette.block((Sudoku.box(i)) % 7)
            }
            startWave(1300)
            postDelayed({ sounds?.play(Sounds.Fx.WIN) }, 150)
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
            postDelayed({ showPanel(Panel.WIN) }, 1300)
            return
        }
        if (res.completedUnits.isNotEmpty()) {
            for (i in 0 until 81) waveDelay[i] = -1f
            for ((n, u) in res.completedUnits.withIndex()) {
                val color = Palette.block(listOf(3, 4, 5, 0, 1, 2)[(u + n) % 6])
                for (i in Sudoku.units[u]) {
                    val dist = abs(Sudoku.row(i) - Sudoku.row(cellIdx)) + abs(Sudoku.col(i) - Sudoku.col(cellIdx))
                    val dl = dist / 12f * 0.5f
                    if (waveDelay[i] < 0f || dl < waveDelay[i]) {
                        waveDelay[i] = dl
                        waveColor[i] = color
                    }
                }
            }
            startWave(800)
            postDelayed({ sounds?.play(Sounds.Fx.UNIT, 0.85f, 1f + 0.08f * (res.completedUnits.size - 1)) }, 80)
            performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
        if (res.digitFinished) {
            val d = game.values[cellIdx]
            showBanner("$d rakamı tamamlandı")
        }
    }

    private fun pop(c: Int) {
        popCell = c
        popT = 0f
        animateValue(260) { popT = it }
    }

    private fun startWave(duration: Long) {
        waveAnim?.cancel()
        waveT = 0f
        waveAnim = animateValue(duration, LinearInterpolator()) { waveT = it }
    }

    private fun showBanner(text: String) {
        bannerText = text
        bannerT = 0f
        bannerAnim?.cancel()
        bannerAnim = animateValue(1800, LinearInterpolator()) { bannerT = it }
    }

    // =====================================================================
    // Yardımcılar
    // =====================================================================

    private fun animateValue(
        duration: Long,
        interpolator: TimeInterpolator = DecelerateInterpolator(),
        startDelay: Long = 0L,
        onEnd: (() -> Unit)? = null,
        update: (Float) -> Unit
    ): ValueAnimator {
        val anim = ValueAnimator.ofFloat(0f, 1f)
        anim.duration = duration
        anim.startDelay = startDelay
        anim.interpolator = interpolator
        anim.addUpdateListener {
            update(it.animatedValue as Float)
            invalidate()
        }
        if (onEnd != null) {
            anim.addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    onEnd()
                    invalidate()
                }
            })
        }
        anim.start()
        return anim
    }
}
