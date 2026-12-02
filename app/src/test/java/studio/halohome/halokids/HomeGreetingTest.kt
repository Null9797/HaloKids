package studio.halohome.halokids

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeGreetingTest {
    @Test
    fun theThreeGreetingsCoverEachLocalHourWithStableBoundaries() {
        val hours = (0..23).map(::homeGreeting)
        assertEquals(List(5) { "晚上好" }, hours.subList(0, 5))
        assertEquals(List(6) { "上午好" }, hours.subList(5, 11))
        assertEquals(List(7) { "中午好" }, hours.subList(11, 18))
        assertEquals(List(6) { "晚上好" }, hours.subList(18, 24))
    }
}
