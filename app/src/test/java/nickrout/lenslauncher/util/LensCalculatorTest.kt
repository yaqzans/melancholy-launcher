package nickrout.lenslauncher.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

// Sanity tests for the equispaced grid maths. Also proves Kotlin compiles and runs in this project.
class LensCalculatorTest {

    @Test
    fun squareScreenWithFourItemsGivesHalfSideSquares() {
        assertEquals(50.0, LensCalculator.calculateOptimalSquareSize(100, 100, 4), 1e-9)
    }

    @Test
    fun squaresAlwaysFitInsideTheScreen() {
        val w = 1080
        val h = 1800
        for (n in 1..300) {
            val s = LensCalculator.calculateOptimalSquareSize(w, h, n)
            val cols = Math.floor(w / s + 1e-9).toInt()
            val rows = Math.floor(h / s + 1e-9).toInt()
            assertTrue("n=$n s=$s does not fit", cols.toLong() * rows >= n)
        }
    }

    @Test
    fun distanceIsEuclidean() {
        assertEquals(5.0, LensCalculator.calculateDistance(0f, 3f, 0f, 4f), 1e-6)
    }
}
