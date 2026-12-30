package com.moaz.pianotiles

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.random.Random

enum class Mode { CLASSIC, ENDLESS }
enum class GameState { READY, PLAYING, WON, LOST }
enum class EndReason { NONE, WRONG_TAP, MISSED }
enum class EventKind { HIT, PERFECT, MISS, WIN }

/** One falling row. Every row has exactly one dark tile, in [column]. */
class Row(val index: Int, val column: Int, var y: Float, var hit: Boolean = false, var flash: Float = 0f)

/**
 * Pure game logic, no Android imports, so it can be unit tested on the JVM.
 * Y grows downward; a row enters above the screen at y = -bandHeight and leaves below at y = height.
 */
class GameEngine(private val random: Random = Random.Default) {

    companion object {
        const val COLUMNS = 4
        const val CLASSIC_TILES = 50
        private const val VISIBLE_ROWS = 8
    }

    var width = 1080f
        private set
    var height = 1920f
        private set

    var mode = Mode.CLASSIC
        private set
    var state = GameState.READY
        private set
    var endReason = EndReason.NONE
        private set

    var score = 0
        private set
    var tilesHit = 0
        private set
    var combo = 0
        private set
    var maxCombo = 0
        private set
    var elapsed = 0f
        private set
    var speed = 0f
        private set

    val rows = ArrayList<Row>()
    val events = ArrayList<EventKind>()

    private var lastColumn = -1
    private var nextIndex = 0

    val bandHeight: Float get() = height / 4f

    /** Tiles below this line count as a perfect hit. */
    val hitZoneTop: Float get() = height * 0.60f

    fun resize(w: Float, h: Float) {
        width = w
        height = h
    }

    fun targetSpeed(): Float {
        val crossing: Float = if (mode == Mode.CLASSIC) {
            val t = (tilesHit / CLASSIC_TILES.toFloat()).coerceIn(0f, 1f)
            val smooth = t * t * (3f - 2f * t)
            3.3f - 2.25f * smooth
        } else {
            val base = 3.3f
            val factor = 1.043f.pow(tilesHit.toFloat())
            max(base / factor, 0.60f)
        }
        return height / crossing
    }

    fun start(m: Mode) {
        mode = m
        state = GameState.PLAYING
        endReason = EndReason.NONE
        rows.clear()
        events.clear()
        score = 0
        tilesHit = 0
        combo = 0
        maxCombo = 0
        elapsed = 0f
        lastColumn = -1
        nextIndex = 0
        speed = targetSpeed()
        var y = -bandHeight
        repeat(VISIBLE_ROWS) {
            rows.add(Row(nextIndex++, pickColumn(), y))
            y -= bandHeight
        }
    }

    private fun pickColumn(): Int {
        if (lastColumn < 0) {
            lastColumn = random.nextInt(COLUMNS)
            return lastColumn
        }
        // Avoid long runs in one column: repeats are allowed, but never more than twice.
        var c = random.nextInt(COLUMNS)
        if (c == lastColumn && random.nextInt(100) < 65) {
            c = (lastColumn + 1 + random.nextInt(COLUMNS - 1)) % COLUMNS
        }
        lastColumn = c
        return c
    }

    fun update(dt: Float) {
        if (state != GameState.PLAYING) return
        val step = dt.coerceIn(0f, 0.05f)
        elapsed += step

        val target = targetSpeed()
        val k = 1f - exp(-step / 0.45f)
        speed += (target - speed) * k

        val dy = speed * step
        for (r in rows) {
            r.y += dy
            if (r.flash > 0f) r.flash = max(0f, r.flash - step * 3.2f)
        }

        // Recycle rows that left the screen.
        val it = rows.iterator()
        while (it.hasNext()) {
            val r = it.next()
            if (r.y > height) {
                if (!r.hit) {
                    lose(EndReason.MISSED)
                    return
                }
                it.remove()
            }
        }

        // Keep the pipe full.
        while (rows.size < VISIBLE_ROWS) {
            val top = rows.lastOrNull()?.y ?: -bandHeight
            rows.add(Row(nextIndex++, pickColumn(), top - bandHeight))
        }
    }

    fun tap(column: Int): EventKind? {
        if (state != GameState.PLAYING) return null
        val row = rows.firstOrNull { !it.hit } ?: return null
        if (row.column != column) {
            lose(EndReason.WRONG_TAP)
            return EventKind.MISS
        }
        row.hit = true
        row.flash = 1f
        tilesHit++
        val perfect = row.y >= hitZoneTop
        if (perfect) {
            score += 2
            combo++
            maxCombo = max(maxCombo, combo)
            events.add(EventKind.PERFECT)
        } else {
            score += 1
            combo = 0
            events.add(EventKind.HIT)
        }
        if (mode == Mode.CLASSIC && tilesHit >= CLASSIC_TILES) {
            state = GameState.WON
            endReason = EndReason.NONE
            events.add(EventKind.WIN)
        }
        return if (perfect) EventKind.PERFECT else EventKind.HIT
    }

    private fun lose(reason: EndReason) {
        state = GameState.LOST
        endReason = reason
        events.add(EventKind.MISS)
    }

    fun drainEvents(): List<EventKind> {
        if (events.isEmpty()) return emptyList()
        val copy = ArrayList(events)
        events.clear()
        return copy
    }

    /** Lowest row that has not been hit yet: the next target. */
    fun nextTarget(): Row? = rows.firstOrNull { !it.hit }
}
