package cn.maple.maple_event_helper

import cn.maple.maple_event_helper.solver.*
import cn.maple.maple_event_helper.vision.*
import org.junit.Test
import org.junit.Assert.*
import java.io.File

class PlannerTest {
    private val rounds = listOf(
            "2453361341835" +
            "3124313631113" +
            "1334213331443" +
            "6223142522152" +
            "4166341546117" +
            "3211112332341" +
            "1415421535123" +
            "3633241334321" +
            "3512551222146" +
            "1143153446321",
            "5115151154113" +
            "1313436817712" +
            "2141312121244" +
            "6451234423533" +
            "1852112427221" +
            "1112262171146" +
            "4314215281153" +
            "5356512183661" +
            "4324271111181" +
            "1321423423226"
    )

    @Test fun wholeBoardBeatsLongest() {
        val board = IntArray(SIZE)
        for (i in 0..3) {
            board[i] = i+1
            board[i+COLS] = 9-i
        }
        // 1-2-3-4 earns 5, but locks out four vertical pairs worth 8.
        assertEquals(5,StarSolver.moves(board).maxOf { it.score })
        val plan = StarSolver.plan(board)
        assertEquals(8,plan.sumOf { it.score })
        assertTrue(plan.all { it.cells.size==2 })
    }

    @Test fun clearOutranksHigherScoringPartialEvenWithZeroBonus() {
        val b = IntArray(SIZE)
        val bottom = listOf(3,3,4,5,5)
        val full = (0..9).map { x ->
            b[x] = 1
            b[COLS+x] = 1
            b[2*COLS+x] = bottom[x%5]
            b[3*COLS+x] = 8-bottom[x%5]
            Move(IntArray(4) { y -> y*COLS+x })
        }
        fun line(row: Int, start: Int, len: Int) = Move(IntArray(len) { row*COLS+start+it })
        val partial = listOf(line(0,0,10),line(1,0,10),
            line(2,0,3),line(2,3,2),line(2,5,3), // leave two fives
            line(3,0,2),line(3,2,3),line(3,5,2),line(3,7,3))
        assertEquals(50,full.sumOf { it.score })
        assertEquals(54,partial.sumOf { it.score })
        assertTrue(partial.all { TapGate.valid(it,b) })
        val time = PlayTime(100L,TraceSpeed.FAST,500L)
        val result = StarSolver.choose(b,time,ClearStatus.FOUND,listOf(partial,full))
        assertTrue(PlanResult.covers(b,result.moves))
        assertEquals(0,result.summarize(b,time).bonus)
        assertTrue(result.summarize(b,time).overtime)
        assertNull(PlanResult(partial,ClearStatus.LIMIT).summarize(b,time).bonus)
        assertFalse(PlanResult.covers(b,full.drop(1)+full.last()))
        assertTrue(PlanResult.covers(b,StarSolver.plan(b,1000)))
    }

    @Test fun impossibleUnknownAndLimitedAreDifferent() {
        val b = IntArray(SIZE)
        b[0]=5; b[1]=5; b[4]=1
        val time = PlayTime.initial(b,null)
        assertEquals(ClearStatus.IMPOSSIBLE,StarSolver.solve(b,time).status)
        b[8]=9 // divisible by ten, but the isolated stars cannot be covered
        assertEquals(ClearStatus.IMPOSSIBLE,StarSolver.solve(b,time).status)
        val options = StarSolver.moves(b)
        assertEquals(ClearStatus.LIMIT,exactCover(b,options,true,Long.MIN_VALUE).status)
        assertEquals(ClearStatus.LIMIT,exactCover(b,options,false,Long.MAX_VALUE).status)
        b[8]=-1
        assertEquals(ClearStatus.UNKNOWN,StarSolver.solve(b,time).status)
        b[8]=0; b[4]=0
        val mid = StarSolver.solve(b,time).summarize(b,time)
        assertTrue(mid.clears)
        assertNull(mid.bonus)
    }

    @Test fun timedOutSearchGetsAnotherChanceOnSmallerBoard() {
        val board = IntArray(SIZE)
        board.fill(5,0,6)
        var calls = 0
        val planner = RoundPlanner { b,time ->
            if (++calls == 1) PlanResult(listOf(Move(intArrayOf(0,1))),ClearStatus.LIMIT)
            else StarSolver.solve(b,time)
        }
        planner.update(board,false)
        planner.update(board,false)
        assertEquals(ClearStatus.LIMIT,planner.forecast!!.status)
        val rest = board.copyOf().also { it.fill(0,0,2) }
        planner.update(rest,false)
        planner.update(rest,false)
        assertEquals(2,calls)
        assertTrue(planner.forecast!!.clears)
    }

    @Test fun confirmedPaceAndIdleTimeChangeTheBonusWithoutRestartingPreview() {
        val b = IntArray(SIZE) { 5 }
        val planner = RoundPlanner()
        fun read(now: Long) = planner.update(b.copyOf(),false,now,TraceSpeed.FAST)
        read(1000)
        val first = read(1100)!!
        val opening = planner.opening!!
        assertEquals(130,opening.covered)
        assertEquals(65,opening.steps)
        assertEquals(39,opening.bonus) // (90,000 - 100 - 1,500 - 65*760) / 1,000
        assertEquals(169,opening.total)
        read(5600)
        assertEquals(36,planner.forecast!!.bonus)
        for (i in first.cells) b[i]=0
        read(5700)
        read(5800)
        assertEquals(128,planner.forecast!!.covered)
        assertTrue(planner.forecast!!.overtime)
        assertSame(opening,planner.opening)
        planner.clear()
        read(5900)
        read(6000)
        assertNull(planner.forecast!!.bonus)
    }

    @Test fun showWholePlanOnceBeforeSteppingThroughIt() {
        val planner = RoundPlanner()
        val b = IntArray(SIZE)
        b[0]=4; b[1]=6; b[4]=3; b[5]=3; b[6]=4
        assertNull(planner.update(b,false))
        assertNull(planner.opening)
        val first = planner.update(b,false)!!
        val opening = planner.opening!!
        assertEquals(6,opening.points)
        assertEquals(2,opening.steps)
        assertEquals(1500L,PlanSummary.PREVIEW_MS)
        val next = b.copyOf().also { for (cell in first.cells) it[cell]=0 }
        planner.update(next,false)
        val second = planner.update(next,false)!!
        assertEquals(opening.points,first.score+second.score)
        assertSame(opening,planner.opening)
        planner.clear()
        assertNull(planner.opening)
        planner.update(b,false)
        planner.update(b,false)
        assertNotSame(opening,planner.opening)
    }

    @Test fun speedPresetsRetainTurnAllowanceAndOriginalTiming() {
        assertEquals(TraceSpeed.FAST, TraceSpeed.fromId(1))
        assertEquals(TraceSpeed.FAST, TraceSpeed.fromId(-1))
        val pair = Move(intArrayOf(0,1))
        val corner = Move(intArrayOf(0,1,14))
        for ((id, durations) in listOf(455L to 625L,260L to 360L,180L to 255L).withIndex()) {
            val speed = TraceSpeed.fromId(id)
            assertEquals(durations.first, speed.holdMs + speed.dragMs(pair))
            assertEquals(durations.second, speed.holdMs + speed.dragMs(corner))
            assertTrue(speed.dragMs(corner) > speed.dragMs(Move(intArrayOf(0,1,2))))
        }
    }

    @Test fun tapChecksStartOnFreshFrameAndReturnToIdle() {
        for (hz in listOf(4,8,12)) {
            val pacer = FramePacer()
            assertTrue(pacer.accept(0,hz))
            pacer.request(TraceSpeed.ORIGINAL,35)
            assertFalse(pacer.accept(35,hz))
            assertTrue(pacer.accept(1000L/hz,hz))
            pacer.request(TraceSpeed.FAST,300 + TapGate.FRESH_FRAME_MS)
            assertFalse(pacer.accept(334,hz))
            assertTrue(pacer.accept(335,hz))
            assertFalse(pacer.accept(384,hz))
            assertTrue(pacer.accept(385,hz))
            pacer.request(TraceSpeed.TURBO,400)
            assertTrue(pacer.accept(400,hz))
            assertFalse(pacer.accept(439,hz))
            assertTrue(pacer.accept(440,hz))
            assertTrue(pacer.accept(750,hz))
            assertFalse(pacer.accept(750+1000L/hz-1,hz))
            assertTrue(pacer.accept(750+1000L/hz,hz))
        }
    }

    @Test fun singleTapNeedsTheSameRouteOnANewerFrame() {
        val gate = TapGate()
        val grid = Grid.estimate(1280,720)
        val m = Move(intArrayOf(0,1,14))
        fun target(t: Long) = TapGate.Target(m,grid,t)
        assertFalse(gate.consume(target(900),950))
        assertFalse(gate.request(target(100),950))
        assertTrue(gate.request(target(1000),1070))
        assertFalse(gate.request(target(1000),1071))
        assertFalse(gate.consume(target(1060),1100))
        assertFalse(gate.consume(target(1080),1100))
        assertTrue(gate.consume(target(1190),1200))
        assertFalse(gate.consume(target(1260),1270))

        assertTrue(gate.request(target(1300),1310))
        assertFalse(gate.consume(TapGate.Target(Move(intArrayOf(2,3)),grid,1400),1450))
        assertNull(gate.pending)
        assertTrue(gate.request(target(1500),1500))
        assertFalse(gate.consume(TapGate.Target(m,grid.copy(x=200f),1610),1650))
        assertTrue(gate.request(target(1800),1810))
        assertFalse(gate.consume(target(2500),2500))
        assertTrue(gate.request(target(2600),2610))
        gate.cancel()
        assertFalse(gate.consume(target(2700),2700))
        assertTrue(gate.request(target(2800),2810))
        assertFalse(gate.consume(null,2850))
        assertNull(gate.pending)
    }

    @Test fun invalidGestureNeverDispatches() {
        val board = IntArray(SIZE)
        board[0]=4; board[1]=2; board[14]=4
        assertTrue(TapGate.valid(Move(intArrayOf(0,1,14)),board))
        for (ids in listOf(intArrayOf(0,14,1),intArrayOf(0,1,0),intArrayOf(0,1),
            intArrayOf(-1,1),intArrayOf(129,130))) assertFalse(TapGate.valid(Move(ids),board))
        board[1]=-1
        assertFalse(TapGate.valid(Move(intArrayOf(0,1,14)),board))
        board[12]=5; board[13]=5
        assertFalse(TapGate.valid(Move(intArrayOf(12,13)),board))
    }

    @Test fun recordedRounds() {
        for ((idx, numbers) in rounds.withIndex()) {
            val b = numbers.map { it.digitToInt() }.toIntArray()
            val plan = StarSolver.plan(b,5000)
            val time = PlayTime.initial(b,TraceSpeed.FAST)
            val estimate = StarSolver.solve(b,time).summarize(b,time)
            assertTrue(estimate.clears)
            assertEquals(SIZE,estimate.covered)
            assertEquals(estimate.points+estimate.bonus!!,estimate.total)
            println("Round ${idx+1} fast: ${estimate.covered} stars, ${estimate.points} + ${estimate.bonus} = ${estimate.total}")
            assertEquals(listOf(167,169)[idx],plan.sumOf { it.score })
            assertEquals(listOf(38,39)[idx],plan.size)
            val totals = TraceSpeed.entries.associateWith { speed ->
                plan.sumOf { speed.holdMs + speed.dragMs(it) }
            }
            println("Round ${idx+1} planned gesture durations (ms): $totals")
            assertTrue(totals.getValue(TraceSpeed.FAST) < totals.getValue(TraceSpeed.ORIGINAL) * 0.6)
            assertTrue(totals.getValue(TraceSpeed.TURBO) < totals.getValue(TraceSpeed.FAST))
            var startCol = -1
            for (step in plan) {
                assertTrue(step.cells.first()%COLS >= startCol)
                startCol = step.cells.first()%COLS
                assertTrue(step.cells.last()%COLS >= startCol)
                assertEquals(10,step.cells.sumOf { b[it] })
                for (i in step.cells) {
                    assertTrue(b[i]>0)
                    b[i]=0
                }
                for ((a,c) in step.cells.toList().zipWithNext()) {
                    assertEquals(1,kotlin.math.abs(a/COLS-c/COLS)+kotlin.math.abs(a%COLS-c%COLS))
                }
            }
            assertTrue(b.all { it==0 })
        }
    }

    @Test fun holdUntilConfirmedAndReplanOnDeviation() {
        var calls = 0
        val planner = RoundPlanner { b,t -> calls++; StarSolver.solve(b,t) }
        val b = IntArray(SIZE)
        b[0]=1; b[1]=9; b[3]=2; b[4]=8; b[6]=3; b[7]=7
        assertNull(planner.update(b,false))
        val start=planner.update(b,false)!!
        val touched = b.copyOf().apply { this[start.cells.first()]=-1 }
        repeat(4) { assertSame(start,planner.update(touched,true)) }
        assertSame(start,planner.update(b,false))
        assertSame(start,planner.update(b,false))
        val cleared = b.copyOf().apply { for (i in start.cells) this[i]=0 }
        assertNull(planner.update(cleared,false))
        val second=planner.update(cleared,false)!!
        assertEquals(1,calls)
        val other = cleared.copyOf().apply { for (i in indices) if (i !in second.cells) this[i]=0 }
        planner.update(other,false)
        assertNotNull(planner.update(other,false))
        assertEquals(2,calls)
        planner.clear()
        assertNull(planner.current)
    }

    @Test fun completedColorsAndActiveYellowNumeral() {
        val reader = StarReader(File("../../assets/templates/stars.txt").readLines())
        val frame = Frame(1280,720,IntArray(1280*720) { 0x392f76 })
        val grid = Grid.estimate(1280,720)
        fun fill(i: Int, radius: Int, color: Int) {
            val center = grid.yAt(i).toInt()*1280 + grid.xAt(i).toInt()
            for (y in -13..13) for (x in -radius..radius) frame.pixels[center+y*1280+x]=color
        }
        // Lit stars occupy most of the grid. Their centres no longer have
        // the purple colour used for locating the gaps.
        for (i in 0 until 105) fill(i,13,listOf(0xefd76e,0x71ce49,0xdf6654)[i%3])
        val mid=reader.read(frame,grid)
        assertTrue(mid.visible)
        assertFalse(mid.blocked)
        assertFalse(mid.dragging)
        assertTrue(mid.board.take(105).all { it==0 })
        fill(108,2,0xefd76e)
        assertTrue(reader.read(frame,grid).dragging)
    }
}

