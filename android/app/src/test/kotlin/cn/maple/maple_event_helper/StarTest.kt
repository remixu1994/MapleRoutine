package cn.maple.maple_event_helper

import cn.maple.maple_event_helper.solver.*
import cn.maple.maple_event_helper.vision.*
import org.junit.Test
import org.junit.Assert.*
import java.io.File
import javax.imageio.ImageIO
import java.awt.image.BufferedImage
import java.awt.RenderingHints
import java.nio.ByteBuffer
import java.nio.ByteOrder

class StarTest {
    @Test fun scoresAndHoles() {
        assertEquals(listOf(2,4,5,7,8,10,12,14,16), (2..10).map { Move(IntArray(it)).score })
        for (index in listOf(2,14,26)) {
            val b = IntArray(SIZE)
            b[0]=5
            b[index]=5
            assertNull(StarSolver.best(b))
        }
        val b = IntArray(SIZE)
        b[12]=5
        b[13]=5
        assertNull(StarSolver.best(b))
        b.fill(0)
        b[0]=4
        b[1]=2
        assertNull(StarSolver.best(b))
        b[14]=4
        assertEquals(1, StarSolver.moves(b).size)
        assertEquals(1, StarSolver.best(b)!!.turns)
        b[1]=-1
        assertNull(StarSolver.best(b))
        b.fill(1,0,10)
        b[14]=0
        assertEquals(16,StarSolver.best(b)!!.score)
    }

    @Test fun solveRepeatedly() {
        val rng = java.util.Random(23)
        val b = IntArray(SIZE) { rng.nextInt(6)+1 }
        var total = 0
        while (true) {
            val m = StarSolver.best(b) ?: break
            assertEquals(10, m.cells.sumOf { b[it] })
            assertEquals(m.cells.size, m.cells.toSet().size)
            for ((a,c) in m.cells.toList().zipWithNext()) {
                assertEquals(1,kotlin.math.abs(a/13-c/13)+kotlin.math.abs(a%13-c%13))
            }
            for (i in m.cells) {
                assertTrue(b[i]>0)
                b[i]=0
            }
            total+=m.score
        }
        assertTrue(total>20)
    }

    @Test fun helpScreens() {
        val reader = StarReader(File("../../assets/templates/stars.txt").readLines())
        val paths = System.getenv("MAPLE_HELP_IMAGES")
        org.junit.Assume.assumeNotNull(paths)
        for (path in paths!!.split(';')) {
            val img = ImageIO.read(File(path))
            val w = img.width
            val h = img.height
            val r = reader.read(Frame(w,h,img.getRGB(0,0,w,h,null,0,w)))
            assertFalse(r.visible)
            assertNull(StarSolver.best(r.board))
        }
    }

    @Test fun emptyAndCoveredCells() {
        val reader = StarReader(File("../../assets/templates/stars.txt").readLines())
        val blank = Frame(1304,600,IntArray(1304*600) { 0x352e79 })
        val grid = Grid.estimate(blank.w,blank.h)
        // Only lit stars are confirmed cleared. Empty purple patches are unknown.
        assertArrayEquals(IntArray(SIZE) { -1 },reader.read(blank,grid).board)
        assertFalse(blank.isBlack())
        val black = Frame(1304,600,IntArray(1304*600))
        assertTrue(black.isBlack())
        assertFalse(reader.read(black).visible)
        val restored = Grid.from(grid.normalized(blank.w,blank.h),blank.w,blank.h)
        for (i in 0 until SIZE) {
            assertEquals(grid.xAt(i),restored.xAt(i),.001f)
            assertEquals(grid.yAt(i),restored.yAt(i),.001f)
        }
    }

    @Test fun midgameRecoversAfterStaleCalibration() = checkRecovery("MAPLE_MIDGAME", listOf(
        "4522332340400","3221233200000","2114633500000","5322243400300","7351341130000",
        "1121236220000","1154822345332","1812261418522","1811111311154","1444516362512"
    ),105)

    private val openingDigits = listOf(
        "3121433211541","1622313236255","1153658352122","7153111114312","3411511113525",
        "1115234545312","4533251521523","2442134362225","4411331224335","5235311261412"
    )

    @Test fun fullBoardRecoversAfterStaleCalibration() =
        checkRecovery("MAPLE_OPENING",openingDigits,130)

    private val seekingDigits = listOf(
        "1223244213632","5362543231132","4521831441522","5262161254126","2316144131111",
        "4531412847861","1423543112116","1544146612352","2151531213613","3431133145421"
    )

    @Test fun seekingBoardRecoversAtAllSizes() =
        checkRecovery("MAPLE_SEEKING",seekingDigits,130)

    @Test fun paddedCaptureHonorsPositionChannelsAndShortFinalRow() {
        val buffer = ByteBuffer.wrap(byteArrayOf(
            7, 1,2,3,-1, 4,5,6,-1, 0,0,0,0, 7,8,9,-1, 10,11,12,-1
        ))
        buffer.position(1)
        val frame = CaptureBuffer().read(2,2,12,buffer)
        assertEquals(0x010203,frame.rgb(0,0))
        assertEquals(0x040506,frame.rgb(1,0))
        assertEquals(0x070809,frame.rgb(0,1))
        assertEquals(0x0a0b0c,frame.rgb(1,1))
        assertEquals(1,buffer.position())
        buffer.limit(buffer.limit()-1)
        assertTrue(runCatching { CaptureBuffer().read(2,2,12,buffer) }.isFailure)
    }

    @Test fun capturedBoardSurvivesColorDifferencesAndLetterboxing() {
        val path=System.getenv("MAPLE_SEEKING")
        org.junit.Assume.assumeNotNull(path)
        val image=ImageIO.read(File(path!!))
        val expected=seekingDigits.joinToString("").map { it.digitToInt() }.toIntArray()
        val reader=StarReader(File("../../assets/templates/stars.txt").readLines())
        val capture=CaptureBuffer()
        val pixels=image.getRGB(0,0,image.width,image.height,null,0,image.width)
        for (mode in listOf("RGBA","BGRA","gray","inset")) {
            val pad=if (mode=="inset") 90 else 0
            val h=image.height+pad*2
            val w=image.width
            val stride=w+16
            val buffer=ByteBuffer.allocate((stride*(h-1)+w)*4).order(ByteOrder.LITTLE_ENDIAN)
            val words=buffer.asIntBuffer()
            for (i in pixels.indices) {
                val c=pixels[i]
                val green=(c ushr 8) and 255
                val word=when(mode) {
                    "BGRA" -> c
                    "gray" -> (green*0x010101) or (255 shl 24)
                    else -> ((c and 255) shl 16) or (c and 0xff00) or ((c ushr 16) and 255) or (255 shl 24)
                }
                words.put((i/w+pad)*stride+i%w,word)
            }
            val frame=capture.read(w,h,stride*4,buffer)
            val r=reader.read(frame)
            println("Seeking $mode: ${r.mode}, purple=${frame.purpleSamples(r.grid)}, digits=${r.board.count{it>0}}")
            assertTrue(mode,r.visible && !r.dragging && !r.blocked)
            assertArrayEquals(mode,expected,r.board)
        }
    }

    @Test fun openingClearsWithThirtySevenVerifiedMoves() {
        val board = openingDigits.joinToString("").map { it.digitToInt() }.toIntArray()
        val plan = StarSolver.plan(board,1500)
        assertTrue(PlanResult.covers(board,plan))
        assertEquals(37,plan.size)
        assertTrue(plan.sumOf { it.score } >= 169)
    }

    private fun checkRecovery(variable: String, rows: List<String>, digits: Int) {
        val source = System.getenv(variable)
        org.junit.Assume.assumeNotNull(source)
        val original = ImageIO.read(File(source!!))
        val reader = StarReader(File("../../assets/templates/stars.txt").readLines())
        val expected = rows.joinToString("").map { it.digitToInt() }.toIntArray()
        for ((w,h) in listOf(2608 to 1200,2086 to 960,1280 to 720)) {
            val image = BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
            val graphics = image.createGraphics()
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            val width = (original.width.toDouble()*h/original.height).toInt()
            graphics.drawImage(original,(w-width)/2,0,width,h,null)
            graphics.dispose()
            val stride = w+18
            val frame = Frame(w,h,image.getRGB(0,0,w,h,null,0,stride),stride)
            val base = Grid.estimate(w,h)
            val off = base.copy(x=base.x+3,y=base.y+2)
            val skew = base.copy(x=base.x+base.dx*.06f,y=base.y-base.dy*.055f)
            val stale = base.copy(x=base.x-base.dx*.15f,dx=base.dx*1.03f)
            for (grid in listOf(null,off,skew,stale)) {
                val r = reader.read(frame,grid)
                assertTrue(r.visible && !r.blocked && !r.dragging)
                assertArrayEquals("$variable width=$w grid=$grid",expected,r.board)
                assertEquals(r.grid,reader.read(frame,r.grid).grid)
            }
            val planner = RoundPlanner()
            val restored = reader.read(frame,skew)
            assertNull(planner.update(restored.board,false,0))
            val stable = reader.read(frame,restored.grid)
            val first = planner.update(stable.board,false,125)!!
            assertTrue(TapGate.valid(first,stable.board))
            val plan = planner.forecast!!
            assertEquals(digits,plan.stars)
            assertEquals(0,plan.unknown)
            assertTrue(plan.steps>0)
            if (digits==105) assertEquals(ClearStatus.IMPOSSIBLE,plan.status)
            val live = stable.board.copyOf()
            var now = 2000L
            var steps = 0
            var covered = 0
            var points = 0
            while (planner.current != null) {
                val move = planner.current!!
                assertTrue(TapGate.valid(move,live))
                for (cell in move.cells) live[cell] = 0
                steps++
                points += move.score
                covered += move.cells.size
                planner.update(live.copyOf(),false,now)
                planner.update(live.copyOf(),false,now+125)
                now+=1000
            }
            if (plan.status != ClearStatus.LIMIT) {
                assertEquals(plan.steps,steps)
                assertEquals(plan.covered,covered)
                assertEquals(plan.points,points)
            }
            if (plan.clears) assertTrue(live.all { it == 0 })
            println("$variable width=$w digits=$digits lit=${SIZE-digits} status=${plan.status} steps=${plan.steps} points=${plan.points} covered=${plan.covered}")
        }
    }

    @Test fun screenshots() {
        val root = File("../../assets/templates/stars.txt")
        val reader = StarReader(root.readLines())
        val source = System.getenv("MAPLE_SCREENSHOT")
        org.junit.Assume.assumeNotNull(source)
        val original = ImageIO.read(File(source!!))
        val rows = listOf("4421161232414","1154234121114","3334242325721","471442431?131",
            "122631142?233","522135141?271","3267211553161","1413133622241","3241131541322","2528312344112")
        val expected = rows.joinToString("")
        for (w in listOf(2608,2086,1956,1304)) {
            val h = (1200.0*w/2608+.5).toInt()
            val img = BufferedImage(w,h,BufferedImage.TYPE_INT_RGB)
            val g = img.createGraphics()
            g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR)
            g.drawImage(original,0,0,w,h,null)
            g.dispose()
            val frame = Frame(w,h,img.getRGB(0,0,w,h,null,0,w))
            val result = reader.read(frame)
            val actual = result.board.joinToString("") { if(it<0) "?" else it.toString() }
            println("width=$w ${result.grid} blocked=${result.blocked} mismatches="+
                expected.indices.filter { expected[it]!=actual[it] }.map { "$it:${expected[it]}>${actual[it]}" })
            assertTrue(result.blocked)
            assertTrue(result.visible)
            assertEquals(expected,actual)
            val path = StarSolver.best(result.board)!!.cells
            assertTrue(path.all { result.board[it] > 0 })
            assertEquals(10,path.sumOf { result.board[it] })
        }
    }
}
