package com.moaz.pianotiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameEngineTest {

    private fun engine(): GameEngine {
        val e = GameEngine(Random(7))
        e.resize(1080f, 1920f)
        return e
    }

    @Test
    fun startingFillsTheScreenWithRows() {
        val e = engine()
        e.start(Mode.CLASSIC)
        assertEquals(GameState.PLAYING, e.state)
        assertTrue(e.rows.size >= 6)
        assertTrue(e.rows.all { it.y < 0f })
        assertTrue(e.rows.all { it.column in 0 until GameEngine.COLUMNS })
    }

    @Test
    fun tappingTheTargetColumnScores() {
        val e = engine()
        e.start(Mode.CLASSIC)
        val target = e.nextTarget()!!
        val event = e.tap(target.column)
        assertNotNull(event)
        assertEquals(1, e.tilesHit)
        assertEquals(1, e.score)
        assertEquals(GameState.PLAYING, e.state)
    }

    @Test
    fun tappingTheWrongColumnEndsTheRun() {
        val e = engine()
        e.start(Mode.CLASSIC)
        val target = e.nextTarget()!!
        val wrong = (target.column + 1) % GameEngine.COLUMNS
        e.tap(wrong)
        assertEquals(GameState.LOST, e.state)
        assertEquals(EndReason.WRONG_TAP, e.endReason)
        assertEquals(0, e.score)
    }

    @Test
    fun lettingATilePassEndsTheRun() {
        val e = engine()
        e.start(Mode.CLASSIC)
        repeat(200) { e.update(0.05f) }
        assertEquals(GameState.LOST, e.state)
        assertEquals(EndReason.MISSED, e.endReason)
    }

    @Test
    fun speedRisesAsTheScoreRises() {
        val slow = engine()
        slow.start(Mode.CLASSIC)
        val v0 = slow.targetSpeed()

        val fast = engine()
        fast.start(Mode.CLASSIC)
        var frames = 0
        var taps = 0
        while (taps < 20 && frames < 2000) {
            if (frames % 5 == 0) {
                fast.nextTarget()?.let { t -> fast.tap(t.column); taps++ }
            }
            fast.update(1f / 60f)
            frames++
        }
        assertTrue("expected at least 20 taps, got $taps", taps == 20)
        assertTrue("speed should climb", fast.targetSpeed() > v0 * 1.4f)
    }

    @Test
    fun hittingLowScoresTwoAndBuildsCombo() {
        val e = engine()
        e.start(Mode.CLASSIC)
        // Let the board fall until the target tile is inside the hit zone.
        var guard = 0
        while (guard < 400 && (e.nextTarget()?.y ?: 0f) < e.hitZoneTop) {
            e.update(1f / 60f)
            guard++
        }
        val target = e.nextTarget()!!
        assertTrue(target.y >= e.hitZoneTop)
        e.tap(target.column)
        assertEquals(2, e.score)
        assertEquals(1, e.combo)
    }

    @Test
    fun classicEndsAfterFiftyTiles() {
        val e = engine()
        e.start(Mode.CLASSIC)
        var frames = 0
        while (e.state == GameState.PLAYING && frames < 6000) {
            if (frames % 4 == 0) {
                e.nextTarget()?.let { t -> e.tap(t.column) }
            }
            e.update(1f / 60f)
            frames++
        }
        assertEquals(GameState.WON, e.state)
        assertEquals(GameEngine.CLASSIC_TILES, e.tilesHit)
        assertTrue(e.elapsed > 0f)
    }

    @Test
    fun endlessNeverWins() {
        val e = engine()
        e.start(Mode.ENDLESS)
        var frames = 0
        while (e.state == GameState.PLAYING && frames < 3000) {
            if (frames % 4 == 0) {
                e.nextTarget()?.let { t -> e.tap(t.column) }
            }
            e.update(1f / 60f)
            frames++
        }
        assertEquals(GameState.PLAYING, e.state)
        assertTrue(e.tilesHit > GameEngine.CLASSIC_TILES)
    }

    @Test
    fun rowsNeverRepeatAwayFromTheEdge() {
        val e = engine()
        e.start(Mode.ENDLESS)
        repeat(300) { e.update(1f / 60f) }
        for (i in 1 until e.rows.size) {
            assertTrue(e.rows[i].index > e.rows[i - 1].index)
        }
    }
}
