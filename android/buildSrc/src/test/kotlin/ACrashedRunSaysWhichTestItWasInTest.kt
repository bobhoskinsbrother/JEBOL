import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.DisplayName
import org.junit.jupiter.api.Test

class ACrashedRunSaysWhichTestItWasInTest {

    private fun readRun(vararg lines: String): DeviceShards.Shard {
        val shard = DeviceShards.Shard(0, "a-phone")
        shard.startRun()
        lines.forEach(shard::read)
        shard.endRun(0)
        return shard
    }

    private fun report(test: String, code: Int): Array<String> = arrayOf(
        "INSTRUMENTATION_STATUS: class=org.jebol.SomeTest",
        "INSTRUMENTATION_STATUS: test=$test",
        "INSTRUMENTATION_STATUS_CODE: $code")

    @Test
    @DisplayName("a run whose app died names the test that was running")
    fun namesTheTest() {
        val shard = readRun(*report("the first", 1), *report("the first", 0), *report("the second", 1),
            "INSTRUMENTATION_RESULT: shortMsg=Process crashed.", "INSTRUMENTATION_CODE: 0")

        assertEquals(listOf("shortMsg=Process crashed., in org.jebol.SomeTest > the second (adb exited 0)"),
            shard.unfinished)
        assertEquals(1, shard.cases.size)
    }

    @Test
    @DisplayName("one whose app died between two tests names the last that ended")
    fun namesTheLastThatEnded() {
        val shard = readRun(*report("the first", 1), *report("the first", 0),
            "INSTRUMENTATION_RESULT: shortMsg=Process crashed.", "INSTRUMENTATION_CODE: 0")

        assertEquals(listOf("shortMsg=Process crashed., after org.jebol.SomeTest > the first (adb exited 0)"),
            shard.unfinished)
    }

    @Test
    @DisplayName("a run that ended has nothing to say")
    fun saysNothingOfAWholeRun() {
        val shard = readRun(*report("the first", 1), *report("the first", 0), "INSTRUMENTATION_CODE: -1")

        assertTrue(shard.completed())
    }
}
