import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForkClaimsTest {

    private val claims = ForkClaims()

    private fun ask(task: String, mostForks: Int, available: Long = 10, fewestForks: Int = 1): Int? =
        claims.grant(ForkRequest(task, memoryEachForkNeeds = 1, mostForks, fewestForks)) { available }

    @Test
    fun `the first task has what the machine has room for`() {
        assertEquals(10, ask("core", mostForks = 20))
        assertEquals(3, ForkClaims().grant(ForkRequest("small", 1, 3, 1)) { 10 })
    }

    @Test
    fun `memory is measured again only when no task holds any`() {
        assertEquals(6, ask("core", mostForks = 6, available = 10))
        assertEquals(4, ask("optional", mostForks = 4, available = 100))
        claims.release("core")
        claims.release("optional")
        assertEquals(40, ask("core", mostForks = 40, available = 100))
    }

    @Test
    fun `a task waits while less than half of what it wants is left, and never starts without room`() {
        assertEquals(8, ask("first", mostForks = 8))
        assertNull(ask("core", mostForks = 10))
        claims.release("first")
        assertEquals(10, ask("core", mostForks = 10))
    }

    @Test
    fun `small tasks leave the room a larger waiting one needs`() {
        val running = (1..10).map { "small $it" }
        running.forEach { assertEquals(1, ask(it, mostForks = 1)) }
        assertNull(ask("core", mostForks = 10))
        running.take(4).forEach { claims.release(it) }
        assertNull(ask("late", mostForks = 1))
        claims.release(running[4])
        assertNull(ask("late", mostForks = 1))
        assertEquals(5, ask("core", mostForks = 10))
        assertNull(ask("late", mostForks = 1))
        claims.release(running[5])
        assertEquals(1, ask("late", mostForks = 1))
    }

    @Test
    fun `however many wait, no more is given than there is`() {
        val given = (1..60).mapNotNull { ask("small $it", mostForks = 1) }
        assertEquals(10, given.sum())
    }

    @Test
    fun `a task that asks for at least two has them once nothing else runs`() {
        assertEquals(2, ask("browsers", mostForks = 4, available = 1, fewestForks = 2))
    }

    @Test
    fun `a task that stopped waiting holds no room for itself`() {
        assertEquals(9, ask("first", mostForks = 9))
        assertNull(ask("core", mostForks = 10))
        assertNull(ask("late", mostForks = 1))
        claims.forget("core")
        assertEquals(1, ask("late", mostForks = 1))
    }
}
