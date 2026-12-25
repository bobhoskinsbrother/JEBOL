data class ForkRequest(val taskPath: String, val memoryEachForkNeeds: Long, val mostForks: Int, val fewestForks: Int)

internal fun forksToRun(affordable: Int, fewest: Int, wanted: Int): Int =
    affordable.coerceIn(fewest, maxOf(fewest, wanted))

class ForkClaims {

    private val held = LinkedHashMap<String, Long>()
    private val roomWaitedFor = LinkedHashMap<String, Long>()

    private var budget = 0L

    fun grant(request: ForkRequest, readBudget: () -> Long): Int? {
        if (held.isEmpty()) {
            budget = readBudget()
        }
        val ceiling = maxOf(1, request.mostForks)
        val wanted = (budget / request.memoryEachForkNeeds).toInt().coerceIn(1, ceiling)
        val fewest = minOf(request.fewestForks, ceiling)
        val leastWorthStarting = maxOf(fewest, (wanted + 1) / 2)
        val roomToStart = leastWorthStarting * request.memoryEachForkNeeds
        val roomForLarger = roomLargerTasksWaitFor(request.taskPath, roomToStart)
        val affordable = ((budget - held.values.sum() - roomForLarger) / request.memoryEachForkNeeds).toInt()
        val nothingElseRunsOrIsLarger = held.isEmpty() && roomForLarger == 0L
        if (!nothingElseRunsOrIsLarger && affordable < leastWorthStarting) {
            roomWaitedFor[request.taskPath] = roomToStart
            return null
        }
        val forks = forksToRun(affordable, fewest, wanted)
        roomWaitedFor.remove(request.taskPath)
        held[request.taskPath] = forks * request.memoryEachForkNeeds
        return forks
    }

    fun release(taskPath: String): Boolean = held.remove(taskPath) != null

    fun forget(taskPath: String) {
        roomWaitedFor.remove(taskPath)
    }

    private fun roomLargerTasksWaitFor(taskPath: String, room: Long): Long =
        roomWaitedFor.filterKeys { it != taskPath }.values.filter { it > room }.maxOrNull() ?: 0L
}
