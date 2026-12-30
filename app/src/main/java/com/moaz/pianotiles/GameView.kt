package com.moaz.pianotiles

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.util.Log
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import androidx.core.content.res.ResourcesCompat
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin

class GameView(context: Context) : View(context) {

    private enum class Screen { MENU, PLAY, OVER }

    private val engine = GameEngine()
    private val store = Store(context)
    private val synth = PianoSynth()

    private var themeIndex = store.themeIndex.coerceIn(0, Themes.all.size - 1)
    private var theme = Themes.all[themeIndex]

    private var screen = Screen.MENU
    private var running = false
    private var lastFrame = 0L
    private var time = 0f

    private var scorePop = 0f
    private var comboPop = 0f
    private var shownCombo = 0
    private var shake = 0f
    private var endAt = 0f
    private var loggedIndex = 0
    private var menuLogged = false

    private var resultScore = 0
    private var resultBest = false
    private var resultWin = false
    private var resultTime = 0f
    private var resultMode = Mode.CLASSIC

    private val rippleX = FloatArray(6)
    private val rippleY = FloatArray(6)
    private val rippleT = FloatArray(6)
    private var rippleHead = 0

    private val buttons = ArrayList<Btn>()
    private class Btn(val id: String, val rect: RectF)

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val bandPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tilePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val darkPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    private val regular: Typeface = ResourcesCompat.getFont(context, R.font.tajawal_regular) ?: Typeface.DEFAULT
    private val bold: Typeface = ResourcesCompat.getFont(context, R.font.tajawal_bold) ?: Typeface.DEFAULT_BOLD

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            val dt = if (lastFrame == 0L) 0f else (frameTimeNanos - lastFrame) / 1_000_000_000f
            lastFrame = frameTimeNanos
            step(dt.coerceIn(0f, 0.05f))
            invalidate()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        isFocusable = true
        isClickable = true
        setBackgroundColor(Color.BLACK)
        textPaint.typeface = regular
        textPaint.textAlign = Paint.Align.CENTER
        boldPaint.typeface = bold
        boldPaint.textAlign = Paint.Align.CENTER
        boldPaint.setShadowLayer(dp(5f), 0f, dp(2f), 0x55000000)
    }

    // ---------------------------------------------------------------- lifecycle

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        startLoop()
    }

    override fun onDetachedFromWindow() {
        stopLoop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE) startLoop() else stopLoop()
    }

    private fun startLoop() {
        if (running) return
        running = true
        lastFrame = 0L
        synth.start()
        Choreographer.getInstance().postFrameCallback(frameCallback)
    }

    private fun stopLoop() {
        if (!running) return
        running = false
        Choreographer.getInstance().removeFrameCallback(frameCallback)
        synth.stop()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        engine.resize(w.toFloat(), h.toFloat())
    }

    // ---------------------------------------------------------------- loop

    private fun step(dt: Float) {
        time += dt
        if (screen == Screen.MENU && !menuLogged) {
            menuLogged = true
            Log.i(
                TAG,
                "MENU best_endless=${store.bestEndless} best_classic=${store.bestClassicScore} " +
                    "best_time=${store.bestClassicTime} theme=$themeIndex"
            )
        }
        if (scorePop > 0f) scorePop = (scorePop - dt * 3.5f).coerceAtLeast(0f)
        if (comboPop > 0f) comboPop = (comboPop - dt * 3.0f).coerceAtLeast(0f)
        if (shake > 0f) shake = (shake - dt * 2.2f).coerceAtLeast(0f)
        for (i in rippleT.indices) if (rippleT[i] > 0f) rippleT[i] = (rippleT[i] - dt * 2.6f).coerceAtLeast(0f)

        if (screen == Screen.PLAY) {
            engine.update(dt)
            logNewRows()
            logTarget()
            drainEvents()
            if (engine.state == GameState.LOST || engine.state == GameState.WON) {
                if (endAt == 0f) endAt = time
                if (time - endAt > 0.45f) finishRun()
            }
        }
    }

    private var lastTargetIndex = -2

    private fun logTarget() {
        val t = engine.nextTarget()
        val idx = t?.index ?: -1
        if (idx != lastTargetIndex) {
            lastTargetIndex = idx
            Log.i(TAG, "TARGET idx=$idx col=${t?.column ?: -1}")
        }
    }

    private fun logNewRows() {
        for (r in engine.rows) {
            if (r.index >= loggedIndex) {
                Log.i(TAG, "ROW ${r.index} col=${r.column}")
                loggedIndex = r.index + 1
            }
        }
    }

    private fun drainEvents() {
        val events = engine.drainEvents()
        for (e in events) {
            when (e) {
                EventKind.HIT -> {
                    synth.note(engine.combo)
                    scorePop = 1f
                    if (engine.combo != shownCombo) {
                        shownCombo = engine.combo
                        comboPop = 1f
                    }
                    Log.i(TAG, "HIT score=${engine.score} tiles=${engine.tilesHit} combo=${engine.combo}")
                }
                EventKind.PERFECT -> {
                    synth.note(engine.combo + 2)
                    scorePop = 1f
                    shownCombo = engine.combo
                    comboPop = 1f
                    Log.i(TAG, "HIT score=${engine.score} tiles=${engine.tilesHit} combo=${engine.combo} perfect=1")
                }
                EventKind.MISS -> {
                    synth.fail()
                    shake = 1f
                    Log.i(TAG, "MISS reason=${engine.endReason}")
                }
                EventKind.WIN -> {
                    synth.win()
                    Log.i(TAG, "WIN score=${engine.score} time=${engine.elapsed}")
                }
            }
        }
    }

    private fun finishRun() {
        resultScore = engine.score
        resultWin = engine.state == GameState.WON
        resultMode = engine.mode
        resultTime = if (resultWin) engine.elapsed else 0f
        resultBest = store.record(engine.mode, engine.score, resultTime)
        screen = Screen.OVER
        Log.i(
            TAG,
            "END mode=${engine.mode} score=$resultScore win=$resultWin time=$resultTime best=$resultBest " +
                "audio_played=${synth.framesPlayed()} notes=${synth.notesPlayed}"
        )
    }

    private fun startGame(mode: Mode) {
        endAt = 0f
        menuLogged = false
        shownCombo = 0
        scorePop = 0f
        comboPop = 0f
        shake = 0f
        loggedIndex = 0
        lastTargetIndex = -2
        engine.start(mode)
        screen = Screen.PLAY
        synth.click()
        logNewRows()
        Log.i(TAG, "START mode=$mode")
    }

    // ---------------------------------------------------------------- input

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked != MotionEvent.ACTION_DOWN) return true
        val x = event.x
        val y = event.y
        when (screen) {
            Screen.PLAY -> {
                val col = (x / (width / GameEngine.COLUMNS.toFloat())).toInt()
                    .coerceIn(0, GameEngine.COLUMNS - 1)
                val before = engine.state
                engine.tap(col)
                addRipple(x, y)
                drainEvents()
                if (before == GameState.PLAYING && engine.state != GameState.PLAYING && endAt == 0f) {
                    endAt = time
                }
                invalidate()
                return true
            }
            Screen.MENU, Screen.OVER -> {
                for (b in buttons) {
                    if (b.rect.contains(x, y)) {
                        onButton(b.id)
                        return true
                    }
                }
            }
        }
        return true
    }

    private fun onButton(id: String) {
        when (id) {
            "classic" -> startGame(Mode.CLASSIC)
            "endless" -> startGame(Mode.ENDLESS)
            "retry" -> startGame(resultMode)
            "home" -> {
                screen = Screen.MENU
                synth.click()
                Log.i(TAG, "MENU best_endless=${store.bestEndless} best_classic=${store.bestClassicScore} best_time=${store.bestClassicTime}")
            }
            else -> {
                if (id.startsWith("theme-")) {
                    val i = id.removePrefix("theme-").toIntOrNull() ?: return
                    if (i in Themes.all.indices) {
                        themeIndex = i
                        theme = Themes.all[i]
                        store.themeIndex = i
                        synth.note(6)
                        Log.i(TAG, "THEME $i")
                    }
                }
            }
        }
    }

    private fun addRipple(x: Float, y: Float) {
        rippleX[rippleHead] = x
        rippleY[rippleHead] = y
        rippleT[rippleHead] = 1f
        rippleHead = (rippleHead + 1) % rippleT.size
    }

    // ---------------------------------------------------------------- drawing

    override fun onDraw(canvas: Canvas) {
        drawCanvas = canvas
        val w = width.toFloat()
        val h = height.toFloat()
        var save = -1
        if (shake > 0f) {
            save = canvas.save()
            canvas.translate(sin(time * 55f) * shake * dp(7f), 0f)
        }
        drawBackground(canvas, w, h)
        buttons.clear()
        when (screen) {
            Screen.MENU -> drawMenu(canvas, w, h)
            Screen.PLAY -> drawPlay(canvas, w, h)
            Screen.OVER -> {
                drawPlay(canvas, w, h)
                drawOver(canvas, w, h)
            }
        }
        if (save >= 0) canvas.restoreToCount(save)
    }

    private fun drawBackground(canvas: Canvas, w: Float, h: Float) {
        bgPaint.shader = LinearGradient(0f, 0f, w * 0.4f, h, theme.top, theme.bottom, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bgPaint)
        bgPaint.shader = null

        // Subtle vertical light bands, like the recording.
        bandPaint.color = Color.WHITE
        val bandW = w / 7f
        for (i in 0 until 7) {
            if (i % 2 == 0) continue
            bandPaint.alpha = 12
            canvas.drawRect(i * bandW + bandW * 0.18f, 0f, i * bandW + bandW * 0.82f, h, bandPaint)
        }
        bandPaint.alpha = 8
        canvas.drawRect(0f, 0f, w, h * 0.22f, bandPaint)
    }

    private val tileRect = RectF()

    private fun drawBoard(canvas: Canvas, w: Float, h: Float) {
        val colW = w / GameEngine.COLUMNS
        val band = engine.bandHeight
        val gap = dp(3f)
        val radius = dp(9f)
        for (r in engine.rows) {
            val top = r.y
            if (top > h + band || top + band < -band) continue
            for (c in 0 until GameEngine.COLUMNS) {
                tileRect.set(
                    c * colW + gap,
                    top + gap,
                    (c + 1) * colW - gap,
                    top + band - gap
                )
                val isTarget = c == r.column
                if (isTarget) {
                    if (!r.hit) {
                        glowPaint.color = theme.glow
                        glowPaint.alpha = 70
                        val spread = dp(4f)
                        tileRect.inset(-spread, -spread)
                        canvas.drawRoundRect(tileRect, radius + spread, radius + spread, glowPaint)
                        tileRect.inset(spread, spread)
                    }
                    darkPaint.color = theme.dark
                    darkPaint.alpha = if (r.hit) 110 else 255
                    canvas.drawRoundRect(tileRect, radius, radius, darkPaint)
                    if (r.flash > 0f) {
                        glowPaint.color = Color.WHITE
                        glowPaint.alpha = (200 * r.flash).toInt()
                        val grow = dp(10f) * r.flash
                        tileRect.inset(-grow, -grow)
                        canvas.drawRoundRect(tileRect, radius + grow, radius + grow, glowPaint)
                        tileRect.inset(grow, grow)
                    }
                } else {
                    tilePaint.color = theme.tile
                    tilePaint.alpha = 242
                    canvas.drawRoundRect(tileRect, radius, radius, tilePaint)
                }
            }
        }
    }

    private fun drawHitLine(canvas: Canvas, w: Float, h: Float) {
        val y = engine.hitZoneTop
        linePaint.color = theme.accent
        linePaint.alpha = 90
        linePaint.strokeWidth = dp(2f)
        canvas.drawLine(0f, y, w, y, linePaint)
        linePaint.alpha = 220
        val pillW = w * 0.14f
        val pillH = dp(4f)
        tileRect.set(w / 2f - pillW / 2f, y - pillH / 2f, w / 2f + pillW / 2f, y + pillH / 2f)
        canvas.drawRoundRect(tileRect, pillH / 2f, pillH / 2f, linePaint)
    }

    private fun drawRipples(canvas: Canvas, w: Float, h: Float) {
        for (i in rippleT.indices) {
            val t = rippleT[i]
            if (t <= 0f) continue
            val p = 1f - t
            glowPaint.color = Color.WHITE
            glowPaint.alpha = (150 * t).toInt()
            glowPaint.strokeWidth = dp(3f)
            glowPaint.style = Paint.Style.STROKE
            canvas.drawCircle(rippleX[i], rippleY[i], dp(18f) + dp(60f) * p, glowPaint)
            glowPaint.style = Paint.Style.FILL
        }
    }

    private fun drawPlay(canvas: Canvas, w: Float, h: Float) {
        drawBoard(canvas, w, h)
        drawHitLine(canvas, w, h)
        drawRipples(canvas, w, h)

        // Soft dark scrim behind the HUD so white text stays readable over white tiles.
        bgPaint.shader = LinearGradient(
            0f, 0f, 0f, h * 0.30f, 0x77000000.toInt(), 0x00000000, Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, w, h * 0.30f, bgPaint)
        bgPaint.shader = null

        // Score
        boldPaint.color = Color.WHITE
        boldPaint.alpha = 255
        val base = w * 0.185f
        boldPaint.textSize = base * (1f + 0.07f * scorePop)
        canvas.drawText(engine.score.toString(), w / 2f, h * 0.135f, boldPaint)

        // Combo
        if (engine.combo >= 2) {
            textPaint.typeface = bold
            textPaint.color = theme.accent
            textPaint.alpha = (255 * min(1f, 0.55f + comboPop * 0.45f)).toInt()
            textPaint.textSize = w * 0.052f * (1f + 0.35f * comboPop)
            canvas.drawText("×" + engine.combo, w / 2f, h * 0.178f, textPaint)
        }

        // Progress / timer
        boldPaint.color = Color.WHITE
        boldPaint.alpha = 235
        boldPaint.textSize = w * 0.045f
        if (engine.mode == Mode.CLASSIC) {
            canvas.drawText("${engine.tilesHit}/${GameEngine.CLASSIC_TILES}", w * 0.14f, h * 0.055f, boldPaint)
        } else {
            canvas.drawText("∞", w * 0.14f, h * 0.055f, boldPaint)
        }
        val secs = engine.elapsed
        val shown = if (engine.mode == Mode.CLASSIC) String.format("%.1f", secs) else String.format("%.0f", secs)
        canvas.drawText(shown, w * 0.86f, h * 0.055f, boldPaint)
    }

    private var drawCanvas: Canvas? = null

    private fun label(
        s: String,
        x: Float,
        y: Float,
        size: Float,
        color: Int,
        alpha: Int,
        bold: Boolean,
        align: Paint.Align = Paint.Align.CENTER
    ) {
        val canvas = drawCanvas ?: return
        val p = if (bold) boldPaint else textPaint
        p.typeface = if (bold) this.bold else regular
        p.color = color
        p.alpha = alpha
        p.textSize = size
        p.textAlign = align
        canvas.drawText(s, x, y, p)
    }

    private fun flushText(canvas: Canvas) {
        // Text is drawn immediately; kept so call sites stay readable.
    }

    private fun card(canvas: Canvas, r: RectF, radius: Float, fill: Int, stroke: Int) {
        cardPaint.style = Paint.Style.FILL
        cardPaint.color = fill
        canvas.drawRoundRect(r, radius, radius, cardPaint)
        cardPaint.style = Paint.Style.STROKE
        cardPaint.strokeWidth = dp(1.2f)
        cardPaint.color = stroke
        canvas.drawRoundRect(r, radius, radius, cardPaint)
        cardPaint.style = Paint.Style.FILL
    }

    private fun drawMenu(canvas: Canvas, w: Float, h: Float) {
        // Faint drifting tiles behind the menu.
        val band = h / 4f
        val scroll = (time * dp(70f)) % band
        val gap = dp(3f)
        for (i in -1..4) {
            val top = i * band + scroll
            for (c in 0 until GameEngine.COLUMNS) {
                tileRect.set(c * (w / 4f) + gap, top + gap, (c + 1) * (w / 4f) - gap, top + band - gap)
                tilePaint.color = Color.WHITE
                tilePaint.alpha = 9
                canvas.drawRoundRect(tileRect, dp(9f), dp(9f), tilePaint)
            }
        }

        label("بيانو تايلز", w / 2f, h * 0.155f, w * 0.135f, Color.WHITE, 255, true)
        label("المربعات النازلة", w / 2f, h * 0.208f, w * 0.046f, Color.WHITE, 200, false)

        // Classic card
        val c1 = RectF(w * 0.075f, h * 0.295f, w * 0.925f, h * 0.415f)
        card(canvas, c1, dp(24f), 0x22FFFFFF, 0x44FFFFFF)
        buttons.add(Btn("classic", c1))
        label("كلاسيك", w * 0.88f, c1.top + h * 0.047f, w * 0.075f, Color.WHITE, 255, true, Paint.Align.RIGHT)
        label("خمسين مربع بوقت", w * 0.88f, c1.top + h * 0.081f, w * 0.037f, Color.WHITE, 185, false, Paint.Align.RIGHT)
        label(store.bestClassicScore.toString(), w * 0.16f, c1.top + h * 0.052f, w * 0.058f, Color.WHITE, 255, true)
        label("أفضل", w * 0.16f, c1.top + h * 0.081f, w * 0.031f, Color.WHITE, 165, false)

        // Endless card
        val c2 = RectF(w * 0.075f, h * 0.435f, w * 0.925f, h * 0.555f)
        card(canvas, c2, dp(24f), 0x22FFFFFF, 0x44FFFFFF)
        buttons.add(Btn("endless", c2))
        label("نهائي", w * 0.88f, c2.top + h * 0.047f, w * 0.075f, Color.WHITE, 255, true, Paint.Align.RIGHT)
        label("لآخر نفس", w * 0.88f, c2.top + h * 0.081f, w * 0.037f, Color.WHITE, 185, false, Paint.Align.RIGHT)
        label(store.bestEndless.toString(), w * 0.16f, c2.top + h * 0.052f, w * 0.058f, Color.WHITE, 255, true)
        label("أفضل", w * 0.16f, c2.top + h * 0.081f, w * 0.031f, Color.WHITE, 165, false)

        // Themes
        label("الثيم", w / 2f, h * 0.635f, w * 0.04f, Color.WHITE, 190, false)
        val spacing = w / 6.6f
        val cy = h * 0.695f
        for (i in Themes.all.indices) {
            val cx = w / 2f + (i - (Themes.all.size - 1) / 2f) * spacing
            val t = Themes.all[i]
            val r = dp(17f)
            bgPaint.shader = LinearGradient(cx - r, cy - r, cx + r, cy + r, t.top, t.bottom, Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, r, bgPaint)
            bgPaint.shader = null
            if (i == themeIndex) {
                linePaint.color = Color.WHITE
                linePaint.alpha = 255
                linePaint.strokeWidth = dp(2.5f)
                linePaint.style = Paint.Style.STROKE
                canvas.drawCircle(cx, cy, r + dp(5f), linePaint)
                linePaint.style = Paint.Style.FILL
            }
            tileRect.set(cx - r - dp(10f), cy - r - dp(10f), cx + r + dp(10f), cy + r + dp(10f))
            buttons.add(Btn("theme-$i", RectF(tileRect)))
        }

        label("المس المربع الغامق قبل ما يعدّي", w / 2f, h * 0.925f, w * 0.04f, Color.WHITE, 150, false)
        flushText(canvas)
    }

    private fun drawOver(canvas: Canvas, w: Float, h: Float) {
        dimPaint.color = Color.argb(238, 8, 8, 14)
        canvas.drawRect(0f, 0f, w, h, dimPaint)

        val panel = RectF(w * 0.08f, h * 0.235f, w * 0.92f, h * 0.82f)
        card(canvas, panel, dp(30f), 0x1AFFFFFF, 0x33FFFFFF)

        val title = if (resultWin) "تمام" else "خلصت"
        label(title, w / 2f, h * 0.315f, w * 0.105f, Color.WHITE, 255, true)

        val reason = when {
            resultWin -> "خلصت الخمسين مربع"
            engine.endReason == EndReason.WRONG_TAP -> "لمست المربع الغلط"
            else -> "المربع عدّى"
        }
        label(reason, w / 2f, h * 0.358f, w * 0.042f, Color.WHITE, 180, false)

        label("نقطتك", w / 2f, h * 0.412f, w * 0.04f, Color.WHITE, 170, false)
        label(resultScore.toString(), w / 2f, h * 0.505f, w * 0.20f, Color.WHITE, 255, true)

        if (resultBest) {
            label("أحسن نتيجة جديدة", w / 2f, h * 0.552f, w * 0.045f, theme.accent, 255, true)
        } else {
            val best = store.bestFor(resultMode)
            label(best.toString(), w / 2f, h * 0.552f, w * 0.05f, Color.WHITE, 220, true)
            label("أحسن نتيجة", w / 2f, h * 0.578f, w * 0.03f, Color.WHITE, 140, false)
        }

        if (resultWin && resultTime > 0f) {
            label(String.format("%.1f", resultTime), w / 2f, h * 0.618f, w * 0.05f, Color.WHITE, 220, true)
            label("وقتك بالثواني", w / 2f, h * 0.641f, w * 0.03f, Color.WHITE, 140, false)
        }

        val retry = RectF(w * 0.17f, h * 0.665f, w * 0.83f, h * 0.728f)
        cardPaint.color = theme.accent
        cardPaint.style = Paint.Style.FILL
        canvas.drawRoundRect(retry, dp(22f), dp(22f), cardPaint)
        buttons.add(Btn("retry", retry))
        label("تاني", w / 2f, retry.centerY() + w * 0.019f, w * 0.055f, Color.WHITE, 255, true)

        val home = RectF(w * 0.17f, h * 0.742f, w * 0.83f, h * 0.798f)
        card(canvas, home, dp(22f), 0x1FFFFFFF, 0x33FFFFFF)
        buttons.add(Btn("home", home))
        label("الرئيسية", w / 2f, home.centerY() + w * 0.016f, w * 0.045f, Color.WHITE, 235, false)

        flushText(canvas)
    }

    private companion object {
        const val TAG = "PianoTiles"
    }
}
